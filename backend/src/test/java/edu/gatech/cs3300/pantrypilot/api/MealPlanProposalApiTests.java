package edu.gatech.cs3300.pantrypilot.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import edu.gatech.cs3300.pantrypilot.mealplan.TestPlans;
import edu.gatech.cs3300.pantrypilot.mealplan.ai.ProviderException.Kind;

// Black-box tests for POST /api/meal-plans/proposals with the AI provider replaced by a
// scripted fake, so no network or API key is needed.
class MealPlanProposalApiTests extends MealPlanApiTestSupport {

	@Test
	void requiresLogin() throws Exception {
		mvc.perform(json(post("/api/meal-plans/proposals"), REQUEST)).andExpect(status().isUnauthorized());
	}

	@Test
	void requiresAHouseholdBeforeCallingTheAi() throws Exception {
		MockHttpSession session = register(uniqueEmail(), "correct horse battery", "Sam");
		mvc.perform(json(post("/api/meal-plans/proposals"), REQUEST).session(session))
			.andExpect(status().isForbidden());
		assertThat(provider.calls()).isEmpty();
	}

	@Test
	void returnsAValidProposalAndSavesItAsADraft() throws Exception {
		provider.thenReturn(TestPlans.validFor(TestPlans.request()));
		MockHttpSession session = userWithHousehold("Sam");

		mvc.perform(json(post("/api/meal-plans/proposals"), REQUEST).session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("VALID"))
			.andExpect(jsonPath("$.plan.days.length()").value(5))
			.andExpect(jsonPath("$.plan.days[0].meals[0].recipe.ingredients[0].unit").value("g"))
			.andExpect(jsonPath("$.violations").isEmpty())
			.andExpect(jsonPath("$.attempts[0].outcome").value("VALID"))
			.andExpect(jsonPath("$.draft.status").value("DRAFT"))
			.andExpect(jsonPath("$.draft.version").value(0))
			.andExpect(jsonPath("$.draft.createdByName").value("Sam"));
	}

	@Test
	void rejectsAnInvalidRequestWithoutCallingTheAi() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		mvc.perform(json(post("/api/meal-plans/proposals"), REQUEST.replace("\"servings\": 2", "\"servings\": 0")).session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.servings").exists());
		assertThat(provider.calls()).isEmpty();
	}

	@Test
	void reportsAMissingApiKeyAsServiceUnavailable() throws Exception {
		provider.thenFail(Kind.NOT_CONFIGURED, "AI meal planning is not set up on this server.");
		MockHttpSession session = userWithHousehold("Sam");

		mvc.perform(json(post("/api/meal-plans/proposals"), REQUEST).session(session))
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.detail").value("AI meal planning is not set up on this server."))
			.andExpect(jsonPath("$.reason").value("NOT_CONFIGURED"));
	}

}
