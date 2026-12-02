package edu.gatech.cs3300.pantrypilot.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;

import edu.gatech.cs3300.pantrypilot.common.ApiException;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanService;
import edu.gatech.cs3300.pantrypilot.mealplan.TestPlans;

// Drafts, explicit approval, and discarding, through the real API and database.
class MealPlanApprovalApiTests extends MealPlanApiTestSupport {

	@Autowired
	MealPlanService plans;

	@Test
	void aValidProposalIsSavedAsADraftAndLogged() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = draftPlan(session);

		mvc.perform(get("/api/meal-plans").session(session))
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].id").value(id))
			.andExpect(jsonPath("$[0].status").value("DRAFT"))
			.andExpect(jsonPath("$[0].request.servings").value(2))
			.andExpect(jsonPath("$[0].plan.days.length()").value(5));
		mvc.perform(get("/api/activity").session(session))
			.andExpect(jsonPath("$[0].action").value("PLAN_DRAFTED"))
			.andExpect(jsonPath("$[0].message").value("Drafted a 5-day meal plan for 2 servings"))
			.andExpect(jsonPath("$[0].actorName").value("Sam"));
	}

	@Test
	void anInvalidProposalIsNotSaved() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		var plan = TestPlans.validFor(TestPlans.request());
		var invalid = new edu.gatech.cs3300.pantrypilot.mealplan.MealPlan(plan.days().subList(0, 3));
		provider.thenReturn(invalid).thenReturn(invalid);

		propose(session).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("INVALID"))
			.andExpect(jsonPath("$.draft").isEmpty());
		mvc.perform(get("/api/meal-plans").session(session)).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void approvingADraftMakesItAvailableForShopping() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = draftPlan(session);
		UUID userId = userId(session);

		assertThatThrownBy(() -> plans.requireApproved(userId, UUID.fromString(id)))
			.isInstanceOf(ApiException.class).hasMessageContaining("Approve this meal plan before using it for a shopping list.");

		approve(session, id, 0).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("APPROVED"))
			.andExpect(jsonPath("$.approvedByName").value("Sam"))
			.andExpect(jsonPath("$.approvedAt").exists())
			.andExpect(jsonPath("$.version").value(1));

		assertThat(plans.requireApproved(userId, UUID.fromString(id)).ingredients()).isNotEmpty();
		mvc.perform(get("/api/meal-plans?status=APPROVED").session(session)).andExpect(jsonPath("$[0].id").value(id));
		mvc.perform(get("/api/meal-plans?status=DRAFT").session(session)).andExpect(jsonPath("$.length()").value(0));
		mvc.perform(get("/api/activity").session(session)).andExpect(jsonPath("$[0].action").value("PLAN_APPROVED"));
	}

	@Test
	void approvalNeedsTheCurrentVersionAndHappensOnce() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = draftPlan(session);

		approve(session, id, 7).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("This meal plan was changed by someone else. Reload to see the latest version."));
		approve(session, id, 0).andExpect(status().isOk());
		approve(session, id, 1).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("This meal plan is already approved."));
	}

	@Test
	void draftsCanBeDiscardedButApprovedPlansCannot() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String draft = draftPlan(session);
		String approved = draftPlan(session);
		approve(session, approved, 0).andExpect(status().isOk());

		mvc.perform(withCsrf(delete("/api/meal-plans/{id}", draft)).session(session)).andExpect(status().isNoContent());
		mvc.perform(get("/api/meal-plans/{id}", draft).session(session)).andExpect(status().isNotFound());
		mvc.perform(withCsrf(delete("/api/meal-plans/{id}", approved)).session(session)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("Approved meal plans cannot be discarded."));
	}

	@Test
	void anotherHouseholdCannotSeeOrChangeAPlan() throws Exception {
		MockHttpSession owner = userWithHousehold("Sam");
		MockHttpSession stranger = userWithHousehold("Alex");
		String id = draftPlan(owner);

		mvc.perform(get("/api/meal-plans/{id}", id).session(stranger)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("That meal plan is not in your household."));
		mvc.perform(get("/api/meal-plans").session(stranger)).andExpect(jsonPath("$.length()").value(0));
		approve(stranger, id, 0).andExpect(status().isNotFound());
		mvc.perform(withCsrf(delete("/api/meal-plans/{id}", id)).session(stranger)).andExpect(status().isNotFound());
		mvc.perform(get("/api/meal-plans/{id}", id).session(owner)).andExpect(jsonPath("$.status").value("DRAFT"));
	}

}
