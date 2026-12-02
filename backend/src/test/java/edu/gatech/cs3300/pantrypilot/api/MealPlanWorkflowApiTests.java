package edu.gatech.cs3300.pantrypilot.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

import edu.gatech.cs3300.pantrypilot.common.ApiException;
import edu.gatech.cs3300.pantrypilot.household.HouseholdMember;
import edu.gatech.cs3300.pantrypilot.household.HouseholdMemberRepository;
import edu.gatech.cs3300.pantrypilot.household.HouseholdRole;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanService;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanningWorkflow;
import edu.gatech.cs3300.pantrypilot.mealplan.Recipe;
import edu.gatech.cs3300.pantrypilot.mealplan.RecipeIngredient;
import edu.gatech.cs3300.pantrypilot.mealplan.TestPlans;
import edu.gatech.cs3300.pantrypilot.mealplan.ai.ProviderException;
import edu.gatech.cs3300.pantrypilot.mealplan.ai.ProviderException.Kind;
import tools.jackson.databind.json.JsonMapper;

// End-to-end tests of the whole MMF 3 workflow (propose -> validate -> repair -> save draft
// -> approve) through the HTTP API and the real database, with the AI replaced by a
// ScriptedProvider so every provider answer and failure is under the test's control.
class MealPlanWorkflowApiTests extends MealPlanApiTestSupport {

	@Autowired
	MealPlanService plans;

	@Autowired
	HouseholdMemberRepository members;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	JsonMapper json;

	private static final MealPlan VALID = TestPlans.validFor(TestPlans.request());

	// Day 3's lunch takes 90 minutes; the request allows 30.
	private static final MealPlan TOO_SLOW = TestPlans.withRecipe(VALID, 2, 0,
		r -> new Recipe(r.name(), r.cuisine(), 90, r.servings(), r.ingredients(), r.steps()));

	// Day 1's dinner uses peanut butter; the request excludes peanut.
	private static final MealPlan HAS_PEANUT = TestPlans.withRecipe(VALID, 0, 1, r -> TestPlans.withIngredients(r,
		List.of(new RecipeIngredient("peanut butter", new BigDecimal("2"), "tbsp"))));

	// --- Invalid plans and the repair limit ---

	@Test
	void aPlanThatBreaksARuleIsRepairedOnceAndTheRepairIsToldWhatWasWrong() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		provider.thenReturn(TOO_SLOW).thenReturn(VALID);

		propose(session).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("VALID"))
			.andExpect(jsonPath("$.attempts.length()").value(2))
			.andExpect(jsonPath("$.attempts[0].outcome").value("INVALID"))
			.andExpect(jsonPath("$.attempts[0].violations[0].path").value("days[2].meals[0].recipe.prepMinutes"))
			.andExpect(jsonPath("$.attempts[1].outcome").value("VALID"))
			.andExpect(jsonPath("$.violations").isEmpty())
			.andExpect(jsonPath("$.draft.status").value("DRAFT"));

		assertThat(provider.calls()).extracting(c -> c.kind()).containsExactly("propose", "repair");
		var repair = provider.calls().get(1);
		assertThat(repair.violations()).extracting(v -> v.path()).containsExactly("days[2].meals[0].recipe.prepMinutes");
		assertThat(json.readValue(repair.previousResponse(), MealPlan.class)).isEqualTo(TOO_SLOW);
	}

	@Test
	void anExcludedFoodIsCaughtEvenIfTheAiIgnoresTheExclusion() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		provider.thenReturn(HAS_PEANUT).thenReturn(HAS_PEANUT);

		propose(session).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("INVALID"))
			.andExpect(jsonPath("$.violations[0].path").value("days[0].meals[1].recipe.ingredients[0].name"))
			.andExpect(jsonPath("$.violations[0].message").value(containsString("peanut")))
			.andExpect(jsonPath("$.draft").isEmpty());
		assertThat(plans.list(userId(session), null)).isEmpty();
	}

	@Test
	void theWorkflowStopsAfterTwoProviderCallsAndSavesNothing() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		// A third, valid answer is scripted but must never be requested.
		provider.thenReturn(TOO_SLOW).thenReturn(HAS_PEANUT).thenReturn(VALID);

		propose(session).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("INVALID"))
			.andExpect(jsonPath("$.attempts.length()").value(MealPlanningWorkflow.MAX_ATTEMPTS))
			.andExpect(jsonPath("$.attempts[1].outcome").value("INVALID"))
			// The violations reported are those of the last attempt, not the first.
			.andExpect(jsonPath("$.violations.length()").value(1))
			.andExpect(jsonPath("$.violations[0].path").value("days[0].meals[1].recipe.ingredients[0].name"))
			.andExpect(jsonPath("$.plan.days[0].meals[1].recipe.ingredients[0].name").value("peanut butter"));

		assertThat(provider.calls()).hasSize(MealPlanningWorkflow.MAX_ATTEMPTS);
		mvc.perform(get("/api/meal-plans").session(session)).andExpect(jsonPath("$.length()").value(0));
		mvc.perform(get("/api/activity").session(session)).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void anUnreadableAnswerIsRepairedWithTheRawTextAndTheParseError() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		provider.thenFail(new ProviderException(Kind.MALFORMED_RESPONSE, "The AI answer was not a meal plan.", "{\"days\": [", null))
			.thenReturn(VALID);

		propose(session).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("VALID"))
			.andExpect(jsonPath("$.attempts[0].outcome").value("MALFORMED"))
			.andExpect(jsonPath("$.attempts[0].violations[0].path").value("response"))
			.andExpect(jsonPath("$.draft.id").exists());

		var repair = provider.calls().get(1);
		assertThat(repair.previousResponse()).isEqualTo("{\"days\": [");
		assertThat(repair.violations()).extracting(v -> v.message()).containsExactly("The AI answer was not a meal plan.");
	}

	@Test
	void twoUnreadableAnswersReturnNoPlanAndSaveNothing() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		provider.thenFail(Kind.MALFORMED_RESPONSE, "Cut off.").thenFail(Kind.MALFORMED_RESPONSE, "Still cut off.");

		propose(session).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("INVALID"))
			.andExpect(jsonPath("$.plan").isEmpty())
			.andExpect(jsonPath("$.violations[0].message").value("Still cut off."))
			.andExpect(jsonPath("$.draft").isEmpty());
		assertThat(plans.list(userId(session), null)).isEmpty();
	}

	// --- Provider failures ---

	// Failures a retry with feedback cannot fix end the workflow at once, on the first call or
	// on the repair call, and nothing is saved either way.
	@ParameterizedTest
	@CsvSource({
		"NOT_CONFIGURED, 503, 1", "UNAVAILABLE, 503, 1", "TIMEOUT, 504, 1", "REFUSED, 422, 1",
		"NOT_CONFIGURED, 503, 2", "UNAVAILABLE, 503, 2", "TIMEOUT, 504, 2", "REFUSED, 422, 2",
	})
	void providerFailuresBecomeProblemDetailsAndSaveNothing(Kind kind, int httpStatus, int failingCall) throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		if (failingCall == 2) {
			provider.thenReturn(TOO_SLOW);
		}
		provider.thenFail(kind, "Provider said: " + kind).thenReturn(VALID);

		propose(session).andExpect(status().is(httpStatus))
			.andExpect(jsonPath("$.detail").value("Provider said: " + kind))
			.andExpect(jsonPath("$.reason").value(kind.name()));
		assertThat(provider.calls()).hasSize(failingCall);
		assertThat(plans.list(userId(session), null)).isEmpty();
	}

	@Test
	void theApiKeyNeverAppearsInAProviderError() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		provider.thenFail(Kind.NOT_CONFIGURED, "AI meal planning is not set up on this server.");

		String body = propose(session).andReturn().getResponse().getContentAsString();
		assertThat(body).doesNotContainIgnoringCase("sk-").doesNotContainIgnoringCase("api key").doesNotContain("Bearer");
	}

	// --- Request validation ---

	@Test
	void malformedRequestsAreRejectedBeforeTheAiIsCalled() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String[] bad = {
			REQUEST.replace("[\"LUNCH\", \"DINNER\"]", "[]"),
			REQUEST.replace("[\"LUNCH\", \"DINNER\"]", "[null]"),
			REQUEST.replace("\"LUNCH\"", "\"SNACK\""),
			REQUEST.replace("\"maxPrepMinutes\": 30", "\"maxPrepMinutes\": 241"),
			REQUEST.replace("[\"peanut\"]", "[\"" + "x".repeat(41) + "\"]"),
			REQUEST.replace("[\"Italian\"]", "[\"a\", \"b\", \"c\", \"d\", \"e\", \"f\"]"),
			"{\"servings\": ",
		};
		for (String body : bad) {
			mvc.perform(json(post("/api/meal-plans/proposals"), body).session(session)).andExpect(status().isBadRequest());
		}
		assertThat(provider.calls()).isEmpty();
	}

	@Test
	void badIdsFiltersAndApprovalBodiesAreClientErrors() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = draftPlan(session);

		mvc.perform(get("/api/meal-plans/not-a-uuid").session(session)).andExpect(status().isBadRequest());
		mvc.perform(get("/api/meal-plans?status=FINISHED").session(session)).andExpect(status().isBadRequest());
		mvc.perform(get("/api/meal-plans/{id}", UUID.randomUUID()).session(session)).andExpect(status().isNotFound());
		mvc.perform(json(post("/api/meal-plans/{id}/approve", id), "{}").session(session)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.version").exists());
		// Without the CSRF header a state change is refused, even with a valid session.
		mvc.perform(post("/api/meal-plans/{id}/approve", id).session(session).contentType(MediaType.APPLICATION_JSON)
			.content("{\"version\": 0}")).andExpect(status().isForbidden());
		mvc.perform(get("/api/meal-plans/{id}", id).session(session)).andExpect(jsonPath("$.status").value("DRAFT"));
	}

	// --- Approval ---

	@Test
	void anotherMemberOfTheHouseholdCanReviewAndApproveADraft() throws Exception {
		MockHttpSession owner = userWithHousehold("Sam");
		MockHttpSession roommate = register(uniqueEmail(), "correct horse battery", "Riley");
		UUID householdId = UUID.fromString(read(mvc.perform(get("/api/auth/me").session(owner)), "$.household.id"));
		members.saveAndFlush(new HouseholdMember(householdId, userId(roommate), HouseholdRole.MEMBER));
		String id = draftPlan(owner);

		mvc.perform(get("/api/meal-plans").session(roommate)).andExpect(jsonPath("$[0].id").value(id))
			.andExpect(jsonPath("$[0].createdByName").value("Sam"));
		approve(roommate, id, 0).andExpect(status().isOk())
			.andExpect(jsonPath("$.approvedByName").value("Riley"))
			.andExpect(jsonPath("$.createdByName").value("Sam"));
		assertThat(plans.requireApproved(userId(owner), UUID.fromString(id)).ingredients()).isEqualTo(VALID.ingredients());
		mvc.perform(get("/api/activity").session(owner))
			.andExpect(jsonPath("$[0].action").value("PLAN_APPROVED"))
			.andExpect(jsonPath("$[0].actorName").value("Riley"))
			.andExpect(jsonPath("$[0].message").value("Approved a 5-day meal plan for 2 servings"));
	}

	@Test
	void twoMembersApprovingAtOnceGetOneSuccessAndOneConflict() throws Exception {
		MockHttpSession owner = userWithHousehold("Sam");
		MockHttpSession roommate = register(uniqueEmail(), "correct horse battery", "Riley");
		UUID householdId = UUID.fromString(read(mvc.perform(get("/api/auth/me").session(owner)), "$.household.id"));
		members.saveAndFlush(new HouseholdMember(householdId, userId(roommate), HouseholdRole.MEMBER));
		String id = draftPlan(owner);

		CountDownLatch start = new CountDownLatch(1);
		List<Callable<Integer>> approvals = new ArrayList<>();
		for (MockHttpSession session : List.of(owner, roommate)) {
			approvals.add(() -> {
				start.await();
				return approve(session, id, 0).andReturn().getResponse().getStatus();
			});
		}
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			List<Future<Integer>> results = approvals.stream().map(pool::submit).toList();
			start.countDown();
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> result : results) {
				statuses.add(result.get());
			}
			assertThat(statuses).containsExactlyInAnyOrder(200, 409);
		} finally {
			pool.shutdownNow();
		}
		mvc.perform(get("/api/meal-plans/{id}", id).session(owner))
			.andExpect(jsonPath("$.status").value("APPROVED"))
			.andExpect(jsonPath("$.version").value(1));
		Integer approvedEvents = jdbc.queryForObject(
			"select count(*) from activity_events where household_id = ? and action = 'PLAN_APPROVED'", Integer.class, householdId);
		assertThat(approvedEvents).isEqualTo(1);
	}

	@Test
	void aStoredPlanThatNoLongerPassesValidationCannotBeApproved() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = draftPlan(session);
		jdbc.update("update meal_plans set plan_json = ? where id = ?", json.writeValueAsString(HAS_PEANUT), UUID.fromString(id));

		approve(session, id, 0).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value(startsWith("This plan no longer meets its constraints")));
		mvc.perform(get("/api/meal-plans/{id}", id).session(session)).andExpect(jsonPath("$.status").value("DRAFT"));
	}

	@Test
	void aDiscardedDraftCannotBeApprovedOrUsedForShopping() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = draftPlan(session);
		mvc.perform(withCsrf(delete("/api/meal-plans/{id}", id)).session(session)).andExpect(status().isNoContent());

		approve(session, id, 0).andExpect(status().isNotFound());
		assertThatThrownBy(() -> plans.requireApproved(userId(session), UUID.fromString(id)))
			.isInstanceOfSatisfying(ApiException.class, e -> notInHousehold(e));
		mvc.perform(get("/api/activity").session(session))
			.andExpect(jsonPath("$[0].action").value("PLAN_DISCARDED"))
			.andExpect(jsonPath("$[1].action").value("PLAN_DRAFTED"));
	}

	// --- Household access ---

	@Test
	void aUserWithoutAHouseholdCannotUseAnyMealPlanRoute() throws Exception {
		MockHttpSession owner = userWithHousehold("Sam");
		String id = draftPlan(owner);
		MockHttpSession loner = register(uniqueEmail(), "correct horse battery", "Jo");
		provider.reset();

		mvc.perform(get("/api/meal-plans").session(loner)).andExpect(status().isForbidden());
		mvc.perform(get("/api/meal-plans/{id}", id).session(loner)).andExpect(status().isForbidden());
		approve(loner, id, 0).andExpect(status().isForbidden());
		mvc.perform(withCsrf(delete("/api/meal-plans/{id}", id)).session(loner)).andExpect(status().isForbidden());
		propose(loner).andExpect(status().isForbidden());
		assertThat(provider.calls()).isEmpty();
	}

	@Test
	void anApprovedPlanIsStillInvisibleToOtherHouseholds() throws Exception {
		MockHttpSession owner = userWithHousehold("Sam");
		MockHttpSession stranger = userWithHousehold("Alex");
		String id = draftPlan(owner);
		approve(owner, id, 0).andExpect(status().isOk());

		mvc.perform(get("/api/meal-plans?status=APPROVED").session(stranger)).andExpect(jsonPath("$.length()").value(0));
		mvc.perform(get("/api/meal-plans/{id}", id).session(stranger)).andExpect(status().isNotFound());
		UUID strangerId = userId(stranger);
		assertThatThrownBy(() -> plans.requireApproved(strangerId, UUID.fromString(id)))
			.isInstanceOfSatisfying(ApiException.class, e -> notInHousehold(e));
		mvc.perform(get("/api/activity").session(stranger)).andExpect(jsonPath("$.length()").value(0));
	}

	// What MMF 4 sees for a plan it may not use: a 404 with a message the UI can show.
	private static void notInHousehold(ApiException e) {
		assertThat(e.getStatusCode().value()).isEqualTo(404);
		assertThat(e.getReason()).isEqualTo("That meal plan is not in your household.");
	}

	@Test
	void unauthenticatedRequestsAreRejected() throws Exception {
		mvc.perform(get("/api/meal-plans")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/meal-plans/{id}", UUID.randomUUID())).andExpect(status().isUnauthorized());
		mvc.perform(json(post("/api/meal-plans/{id}/approve", UUID.randomUUID()), "{\"version\": 0}")).andExpect(status().isUnauthorized());
		assertThat(provider.calls()).isEmpty();
	}

}
