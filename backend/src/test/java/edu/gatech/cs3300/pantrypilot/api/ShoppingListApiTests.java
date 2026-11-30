package edu.gatech.cs3300.pantrypilot.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import tools.jackson.databind.json.JsonMapper;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;
import edu.gatech.cs3300.pantrypilot.mealplan.Recipe;
import edu.gatech.cs3300.pantrypilot.mealplan.TestPlans;

class ShoppingListApiTests extends ApiTestSupport {

	private final JsonMapper json = JsonMapper.builder().build();

	@Test
	void aPlanBecomesOneLinePerIngredientAfterStockIsSubtracted() throws Exception {
		MockHttpSession session = userWithHousehold("Ada");
		mvc.perform(json(post("/api/items"),
			"{\"name\": \"spaghetti\", \"quantity\": 500, \"unit\": \"g\", \"category\": \"Pasta\", \"location\": \"Pantry\"}")
			.session(session)).andExpect(status().isCreated());

		mvc.perform(json(post("/api/shopping-lists"), planBody(TestPlans.request())).session(session))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.lines.length()").value(2))
			.andExpect(jsonPath("$.lines[0].name").value("spaghetti"))
			.andExpect(jsonPath("$.lines[0].quantity").value(1500))
			.andExpect(jsonPath("$.lines[0].unit").value("g"))
			.andExpect(jsonPath("$.lines[0].source").value("plan"))
			.andExpect(jsonPath("$.lines[1].name").value("tomato"))
			.andExpect(jsonPath("$.lines[1].quantity").value(30))
			.andExpect(jsonPath("$.lines[1].unit").value("each"));
	}

	@Test
	void anInvalidPlanIsRejectedAndAnExtraCanBeAdded() throws Exception {
		MockHttpSession session = userWithHousehold("Ada");
		MealPlanRequest request = TestPlans.request();
		MealPlan bad = TestPlans.withRecipe(TestPlans.validFor(request), 0, 0,
			recipe -> new Recipe(recipe.name(), recipe.cuisine(), recipe.prepMinutes(), 1, recipe.ingredients(), recipe.steps()));
		mvc.perform(json(post("/api/shopping-lists"), json.writeValueAsString(Map.of("request", request, "plan", bad))).session(session))
			.andExpect(status().isBadRequest());

		String created = mvc.perform(json(post("/api/shopping-lists"),
			"{\"extras\":[{\"name\":\"Paper towels\",\"quantity\":2,\"unit\":\"pack\"}]}").session(session))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.lines[0].source").value("extra"))
			.andExpect(jsonPath("$.lines[0].name").value("paper towels"))
			.andReturn().getResponse().getContentAsString();
		String id = com.jayway.jsonpath.JsonPath.read(created, "$.id");

		mvc.perform(json(post("/api/shopping-lists/{id}/lines", id),
			"{\"name\":\"Soap\",\"quantity\":1,\"unit\":\"bar\"}").session(session))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.name").value("soap"));
	}

	@Test
	void anotherHouseholdCannotReadTheListAndAUserWithoutOneIsForbidden() throws Exception {
		MockHttpSession ada = userWithHousehold("Ada");
		MockHttpSession bob = userWithHousehold("Bob");
		String id = read(mvc.perform(json(post("/api/shopping-lists"),
			"{\"extras\":[{\"name\":\"rice\",\"quantity\":1,\"unit\":\"cup\"}]}").session(ada)).andExpect(status().isCreated()), "$.id");

		mvc.perform(get("/api/shopping-lists/{id}", id).session(bob)).andExpect(status().isNotFound());
		mvc.perform(get("/api/shopping-lists").session(ada)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));

		MockHttpSession stranger = register(uniqueEmail(), "correct horse battery", "Sam");
		mvc.perform(json(post("/api/shopping-lists"), "{\"extras\":[{\"name\":\"rice\",\"quantity\":1,\"unit\":\"cup\"}]}")
			.session(stranger)).andExpect(status().isForbidden());
	}

	@Test
	void aPurchaseAddsStockOnceAndASecondSubmissionIsRejected() throws Exception {
		MockHttpSession session = userWithHousehold("Ada");
		String created = mvc.perform(json(post("/api/shopping-lists"),
			"{\"extras\":[{\"name\":\"rice\",\"quantity\":2,\"unit\":\"cup\"}]}").session(session))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String listId = com.jayway.jsonpath.JsonPath.read(created, "$.id");
		String lineId = com.jayway.jsonpath.JsonPath.read(created, "$.lines[0].id");
		String body = "{\"submissionId\":\"buy-1\",\"lineIds\":[\"%s\"]}".formatted(lineId);

		mvc.perform(json(post("/api/shopping-lists/{id}/purchase", listId), body).session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.submissionId").value("buy-1"));
		mvc.perform(get("/api/items").session(session))
			.andExpect(jsonPath("$[0].name").value("rice"))
			.andExpect(jsonPath("$[0].quantity").value(2));
		mvc.perform(json(post("/api/shopping-lists/{id}/purchase", listId), body).session(session)).andExpect(status().isOk());
		mvc.perform(get("/api/items").session(session)).andExpect(jsonPath("$[0].quantity").value(2));
		mvc.perform(json(post("/api/shopping-lists/{id}/purchase", listId),
			"{\"submissionId\":\"buy-2\",\"lineIds\":[\"%s\"]}".formatted(lineId)).session(session))
			.andExpect(status().isConflict());
		mvc.perform(get("/api/items").session(session)).andExpect(jsonPath("$[0].quantity").value(2));
	}

	private String planBody(MealPlanRequest request) throws Exception {
		return json.writeValueAsString(Map.of("request", request, "plan", TestPlans.validFor(request)));
	}

}
