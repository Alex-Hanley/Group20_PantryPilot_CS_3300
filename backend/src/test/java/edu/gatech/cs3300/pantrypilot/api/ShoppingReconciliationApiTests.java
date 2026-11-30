package edu.gatech.cs3300.pantrypilot.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import com.jayway.jsonpath.JsonPath;

import tools.jackson.databind.json.JsonMapper;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;
import edu.gatech.cs3300.pantrypilot.mealplan.RecipeIngredient;
import edu.gatech.cs3300.pantrypilot.mealplan.TestPlans;
import edu.gatech.cs3300.pantrypilot.shopping.ShortageCalculator;
import edu.gatech.cs3300.pantrypilot.shopping.ShortageCalculator.Shortage;

// The shopping path from a plan to a purchase: shortages, conversions, a repeated
// submission, and a purchase that fails partway through.
class ShoppingReconciliationApiTests extends ApiTestSupport {

	private final JsonMapper json = JsonMapper.builder().build();

	@Test
	void gramsOfStockCoverPartOfAKilogramNeed() throws Exception {
		MockHttpSession session = userWithHousehold("Ada");
		mvc.perform(json(post("/api/items"),
			"{\"name\": \"Flour\", \"quantity\": 500, \"unit\": \"g\", \"category\": \"Baking\", \"location\": \"Pantry\"}")
			.session(session)).andExpect(status().isCreated());

		mvc.perform(json(post("/api/shopping-lists"), planBody("flour", "1", "kg")).session(session))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.lines.length()").value(1))
			.andExpect(jsonPath("$.lines[0].name").value("flour"))
			.andExpect(jsonPath("$.lines[0].quantity").value(9.5))
			.andExpect(jsonPath("$.lines[0].unit").value("kg"))
			.andExpect(jsonPath("$.lines[0].conversionIssue").doesNotExist());
	}

	@Test
	void anUnsupportedPantryUnitIsFlaggedInsteadOfGuessed() throws Exception {
		MockHttpSession session = userWithHousehold("Ada");
		mvc.perform(json(post("/api/items"),
			"{\"name\": \"cilantro\", \"quantity\": 2, \"unit\": \"bunch\", \"category\": \"Produce\", \"location\": \"Fridge\"}")
			.session(session)).andExpect(status().isCreated());

		mvc.perform(json(post("/api/shopping-lists"), planBody("cilantro", "1", "cup")).session(session))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.lines[0].quantity").value(10))
			.andExpect(jsonPath("$.lines[0].unit").value("cup"))
			.andExpect(jsonPath("$.lines[0].conversionIssue").value("Cannot convert bunch to cup."));
	}

	@Test
	void theSamePurchaseSubmissionDoesNotAddStockTwice() throws Exception {
		MockHttpSession session = userWithHousehold("Ada");
		String created = mvc.perform(json(post("/api/shopping-lists"),
			"{\"extras\":[{\"name\":\"rice\",\"quantity\":2,\"unit\":\"cup\"}]}").session(session))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String listId = JsonPath.read(created, "$.id");
		String lineId = JsonPath.read(created, "$.lines[0].id");
		String body = "{\"submissionId\":\"buy-1\",\"lineIds\":[\"%s\"]}".formatted(lineId);

		mvc.perform(json(post("/api/shopping-lists/{id}/purchase", listId), body).session(session)).andExpect(status().isOk());
		mvc.perform(json(post("/api/shopping-lists/{id}/purchase", listId), body).session(session)).andExpect(status().isOk());
		mvc.perform(get("/api/items").session(session)).andExpect(jsonPath("$[0].quantity").value(2));
	}

	@Test
	void aPurchaseThatCannotStoreTheLaterLineRollsBackTheEarlierLine() throws Exception {
		MockHttpSession session = userWithHousehold("Ada");
		mvc.perform(json(post("/api/items"),
			"{\"name\": \"rice\", \"quantity\": 1, \"unit\": \"g\", \"category\": \"Grains\", \"location\": \"Pantry\"}")
			.session(session)).andExpect(status().isCreated());
		String created = mvc.perform(json(post("/api/shopping-lists"),
			"{\"extras\":[{\"name\":\"flour\",\"quantity\":1,\"unit\":\"cup\"},{\"name\":\"rice\",\"quantity\":1000000000,\"unit\":\"kg\"}]}")
			.session(session)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String listId = JsonPath.read(created, "$.id");
		String flour = JsonPath.read(created, "$.lines[0].id");
		String rice = JsonPath.read(created, "$.lines[1].id");

		mvc.perform(json(post("/api/shopping-lists/{id}/purchase", listId),
			"{\"submissionId\":\"buy-too-big\",\"lineIds\":[\"%s\",\"%s\"]}".formatted(flour, rice)).session(session))
			.andExpect(status().isBadRequest());

		mvc.perform(get("/api/items").session(session))
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].name").value("rice"))
			.andExpect(jsonPath("$[0].quantity").value(1));
		mvc.perform(get("/api/shopping-lists/{id}", listId).session(session))
			.andExpect(jsonPath("$.submissionId").doesNotExist());
	}

	@Test
	void stockPastItsBestByDoesNotCoverANeed() {
		LocalDate today = LocalDate.of(2026, 6, 1);
		List<Shortage> shortages = ShortageCalculator.missing(
			List.of(new RecipeIngredient("milk", new BigDecimal("1"), "cup")),
			List.of(new ShortageCalculator.Stock("Milk", new BigDecimal("5"), "cup", today.minusDays(1))),
			today);
		assertEquals(1, shortages.size());
		assertEquals(0, new BigDecimal("1").compareTo(shortages.get(0).quantity()));
		assertNull(shortages.get(0).conversionIssue());
	}

	// Ten meals, each needing the same ingredient, so the shortage is ten times that amount.
	private String planBody(String name, String quantity, String unit) throws Exception {
		MealPlanRequest request = TestPlans.request();
		MealPlan plan = TestPlans.validFor(request);
		RecipeIngredient ingredient = new RecipeIngredient(name, new BigDecimal(quantity), unit);
		for (int day = 0; day < 5; day++) {
			for (int meal = 0; meal < request.mealTypes().size(); meal++) {
				int dayIndex = day;
				int mealIndex = meal;
				plan = TestPlans.withRecipe(plan, dayIndex, mealIndex,
					recipe -> TestPlans.withIngredients(recipe, List.of(ingredient)));
			}
		}
		return json.writeValueAsString(java.util.Map.of("request", request, "plan", plan));
	}

}
