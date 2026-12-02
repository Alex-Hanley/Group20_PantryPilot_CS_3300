package edu.gatech.cs3300.pantrypilot.mealplan;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import tools.jackson.databind.json.JsonMapper;

// White-box tests for the meal-plan request and response models: normalization, bean
// validation limits, and the JSON shape shared with the frontend and MMF 4.
class MealPlanContractTests {

	private static ValidatorFactory factory;
	private static Validator validator;
	private final JsonMapper json = JsonMapper.builder().build();

	@BeforeAll
	static void createValidator() {
		factory = Validation.buildDefaultValidatorFactory();
		validator = factory.getValidator();
	}

	@AfterAll
	static void closeValidator() {
		factory.close();
	}

	private static MealPlanRequest request(int servings, int maxPrepMinutes, List<String> exclusions, List<String> cuisines) {
		return new MealPlanRequest(servings, List.of(MealType.DINNER), maxPrepMinutes, exclusions, cuisines);
	}

	private static Set<String> invalidFields(Set<ConstraintViolation<MealPlanRequest>> violations) {
		return violations.stream().map(v -> v.getPropertyPath().toString().replaceAll("\\[.*", "")).collect(java.util.stream.Collectors.toSet());
	}

	@Test
	void normalizesListsBeforeValidation() {
		MealPlanRequest request = new MealPlanRequest(2, Arrays.asList(MealType.DINNER, null, MealType.BREAKFAST, MealType.DINNER),
			30, Arrays.asList(" Peanut ", "peanut", "", null, "Shellfish"), null);

		assertThat(request.mealTypes()).containsExactly(MealType.BREAKFAST, MealType.DINNER);
		assertThat(request.exclusions()).containsExactly("Peanut", "Shellfish");
		assertThat(request.normalizedExclusions()).containsExactly("peanut", "shellfish");
		assertThat(request.cuisines()).isEmpty();
		assertThat(validator.validate(request)).isEmpty();
	}

	@Test
	void acceptsTheBoundaryValues() {
		assertThat(validator.validate(request(1, 10, List.of(), List.of()))).isEmpty();
		assertThat(validator.validate(request(12, 240, List.of("x".repeat(40)), List.of("y".repeat(30))))).isEmpty();
	}

	@Test
	void rejectsValuesJustOutsideTheLimits() {
		assertThat(invalidFields(validator.validate(request(0, 9, List.of(), List.of())))).containsExactlyInAnyOrder("servings", "maxPrepMinutes");
		assertThat(invalidFields(validator.validate(request(13, 241, List.of(), List.of())))).containsExactlyInAnyOrder("servings", "maxPrepMinutes");
		assertThat(invalidFields(validator.validate(request(2, 30, List.of("x".repeat(41)), List.of("y".repeat(31))))))
			.containsExactlyInAnyOrder("exclusions", "cuisines");
	}

	@Test
	void limitsHowManyExclusionsAndCuisinesCanBeSent() {
		List<String> exclusions = java.util.stream.IntStream.rangeClosed(1, 21).mapToObj(i -> "food " + i).toList();
		List<String> cuisines = List.of("a", "b", "c", "d", "e", "f");
		assertThat(invalidFields(validator.validate(request(2, 30, exclusions, cuisines)))).containsExactlyInAnyOrder("exclusions", "cuisines");
	}

	@Test
	void requiresAtLeastOneMealType() {
		assertThat(invalidFields(validator.validate(new MealPlanRequest(2, List.of(), 30, null, null)))).containsExactly("mealTypes");
		assertThat(invalidFields(validator.validate(new MealPlanRequest(2, null, 30, null, null)))).containsExactly("mealTypes");
	}

	@Test
	void readsTheDocumentedRequestJson() throws Exception {
		MealPlanRequest request = json.readValue("""
			{"servings": 4, "mealTypes": ["DINNER", "LUNCH"], "maxPrepMinutes": 45,
			 "exclusions": ["peanut"], "cuisines": ["Mexican"]}""", MealPlanRequest.class);
		assertThat(request).isEqualTo(new MealPlanRequest(4, List.of(MealType.LUNCH, MealType.DINNER), 45, List.of("peanut"), List.of("Mexican")));
	}

	@Test
	void readsAPlanAndListsEveryIngredientInOrder() throws Exception {
		MealPlan plan = json.readValue("""
			{"days": [
			  {"day": 1, "meals": [{"mealType": "DINNER", "recipe": {"name": "Rice bowl", "cuisine": "Korean", "prepMinutes": 25,
			    "servings": 2, "ingredients": [{"name": "rice", "quantity": 1.5, "unit": "cup"}, {"name": "egg", "quantity": 2, "unit": "each"}],
			    "steps": ["Cook rice.", "Fry eggs."]}}]},
			  {"day": 2, "meals": [{"mealType": "DINNER", "recipe": {"name": "Pasta", "cuisine": "Italian", "prepMinutes": 20,
			    "servings": 2, "ingredients": [{"name": "spaghetti", "quantity": 200, "unit": "g"}], "steps": ["Boil."]}}]}
			]}""", MealPlan.class);

		assertThat(plan.ingredients()).containsExactly(
			new RecipeIngredient("rice", new BigDecimal("1.5"), "cup"),
			new RecipeIngredient("egg", new BigDecimal("2"), "each"),
			new RecipeIngredient("spaghetti", new BigDecimal("200"), "g"));
	}

	@Test
	void toleratesMissingFieldsSoTheValidatorCanReportThem() throws Exception {
		MealPlan plan = json.readValue("""
			{"days": [{"day": 1, "meals": [{"mealType": "DINNER", "recipe": {"name": "Toast"}}, null]}, null]}""", MealPlan.class);

		Recipe recipe = plan.days().get(0).meals().get(0).recipe();
		assertThat(recipe.ingredients()).isEmpty();
		assertThat(recipe.steps()).isEmpty();
		assertThat(plan.days()).hasSize(2).containsNull();
		assertThat(plan.ingredients()).isEmpty();
		assertThat(new MealPlan(null).days()).isEmpty();
	}

	@Test
	void writesQuantitiesAsExactDecimals() throws Exception {
		String written = json.writeValueAsString(new RecipeIngredient("milk", new BigDecimal("0.1"), "l"));
		assertThat(written).isEqualTo("{\"name\":\"milk\",\"quantity\":0.1,\"unit\":\"l\"}");
	}

}
