package edu.gatech.cs3300.pantrypilot.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;

import edu.gatech.cs3300.pantrypilot.mealplan.ScriptedProvider;
import edu.gatech.cs3300.pantrypilot.mealplan.TestPlans;

// Shared setup for the meal-plan API tests: the real application and database, with the AI
// provider replaced by a ScriptedProvider. All subclasses share one Spring context.
@Import(MealPlanApiTestSupport.FakeAi.class)
abstract class MealPlanApiTestSupport extends ApiTestSupport {

	@TestConfiguration(proxyBeanMethods = false)
	static class FakeAi {

		@Bean
		@Primary
		ScriptedProvider scriptedProvider() {
			return new ScriptedProvider();
		}

	}

	// Matches TestPlans.request(), so TestPlans.validFor(TestPlans.request()) is a valid answer.
	static final String REQUEST = """
		{"servings": 2, "mealTypes": ["LUNCH", "DINNER"], "maxPrepMinutes": 30,
		 "exclusions": ["peanut"], "cuisines": ["Italian"]}""";

	@Autowired
	ScriptedProvider provider;

	@BeforeEach
	void resetProvider() {
		provider.reset();
	}

	ResultActions propose(MockHttpSession session) throws Exception {
		return mvc.perform(json(post("/api/meal-plans/proposals"), REQUEST).session(session));
	}

	// Has the fake AI answer with a valid plan and returns the id of the saved draft.
	String draftPlan(MockHttpSession session) throws Exception {
		provider.thenReturn(TestPlans.validFor(TestPlans.request()));
		return read(propose(session).andExpect(status().isOk()), "$.draft.id");
	}

	ResultActions approve(MockHttpSession session, String planId, long version) throws Exception {
		return mvc.perform(json(post("/api/meal-plans/{id}/approve", planId), "{\"version\": %d}".formatted(version)).session(session));
	}

	UUID userId(MockHttpSession session) throws Exception {
		return UUID.fromString(read(mvc.perform(get("/api/auth/me").session(session)), "$.id"));
	}

}
