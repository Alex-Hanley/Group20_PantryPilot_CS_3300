package edu.gatech.cs3300.pantrypilot.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockHttpSession;

import edu.gatech.cs3300.pantrypilot.mealplan.ScriptedProvider;
import edu.gatech.cs3300.pantrypilot.mealplan.TestPlans;
import edu.gatech.cs3300.pantrypilot.mealplan.ai.ProviderException.Kind;

// Black-box tests for POST /api/meal-plans/proposals with the AI provider replaced by a
// scripted fake, so no network or API key is needed.
@Import(MealPlanProposalApiTests.FakeAi.class)
class MealPlanProposalApiTests extends ApiTestSupport {

	@TestConfiguration(proxyBeanMethods = false)
	static class FakeAi {

		@Bean
		@Primary
		ScriptedProvider scriptedProvider() {
			return new ScriptedProvider();
		}

	}

	static final String REQUEST = """
		{"servings": 2, "mealTypes": ["LUNCH", "DINNER"], "maxPrepMinutes": 30,
		 "exclusions": ["peanut"], "cuisines": ["Italian"]}""";

	@Autowired
	ScriptedProvider provider;

	@BeforeEach
	void resetProvider() {
		provider.reset();
	}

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
	void returnsAValidProposal() throws Exception {
		provider.thenReturn(TestPlans.validFor(TestPlans.request()));
		MockHttpSession session = userWithHousehold("Sam");

		mvc.perform(json(post("/api/meal-plans/proposals"), REQUEST).session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("VALID"))
			.andExpect(jsonPath("$.plan.days.length()").value(5))
			.andExpect(jsonPath("$.plan.days[0].meals[0].recipe.ingredients[0].unit").value("g"))
			.andExpect(jsonPath("$.violations").isEmpty())
			.andExpect(jsonPath("$.attempts[0].outcome").value("VALID"));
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
