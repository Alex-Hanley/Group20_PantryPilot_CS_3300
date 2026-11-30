package edu.gatech.cs3300.pantrypilot.mealplan.validation;

import static edu.gatech.cs3300.pantrypilot.mealplan.TestPlans.request;
import static edu.gatech.cs3300.pantrypilot.mealplan.TestPlans.validFor;
import static edu.gatech.cs3300.pantrypilot.mealplan.TestPlans.withIngredients;
import static edu.gatech.cs3300.pantrypilot.mealplan.TestPlans.withRecipe;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;
import edu.gatech.cs3300.pantrypilot.mealplan.MealType;
import edu.gatech.cs3300.pantrypilot.mealplan.PlannedDay;
import edu.gatech.cs3300.pantrypilot.mealplan.PlannedMeal;
import edu.gatech.cs3300.pantrypilot.mealplan.Recipe;
import edu.gatech.cs3300.pantrypilot.mealplan.RecipeIngredient;

// White-box tests for every rule in MealPlanValidator. Each test starts from a valid plan
// and breaks one thing, then checks the exact path and message reported.
class MealPlanValidatorTests {

	private final MealPlanValidator validator = new MealPlanValidator();
	private final MealPlanRequest request = request();
	private final MealPlan valid = validFor(request);

	private List<String> violations(MealPlan plan) {
		return validator.validate(request, plan).stream().map(Violation::toString).toList();
	}

	private static Recipe recipe(Recipe base, Integer prepMinutes, Integer servings) {
		return new Recipe(base.name(), base.cuisine(), prepMinutes, servings, base.ingredients(), base.steps());
	}

	@Test
	void acceptsAPlanThatMeetsEveryConstraint() {
		assertThat(validator.validate(request, valid)).isEmpty();
	}

	@Test
	void reportsAMissingPlan() {
		assertThat(validator.validate(request, null)).containsExactly(new Violation("plan", "is missing"));
	}

	// Structure

	@Test
	void requiresExactlyFiveDays() {
		assertThat(violations(new MealPlan(valid.days().subList(0, 4)))).containsExactly("days: must contain exactly 5 days, found 4");
		assertThat(violations(new MealPlan(List.of()))).containsExactly("days: must contain exactly 5 days, found 0");
	}

	@Test
	void requiresDaysNumberedOneToFiveInOrder() {
		List<PlannedDay> days = new ArrayList<>(valid.days());
		days.set(1, new PlannedDay(3, days.get(1).meals()));
		days.set(2, new PlannedDay(null, days.get(2).meals()));
		assertThat(violations(new MealPlan(days))).containsExactly("days[1].day: must be 2, found 3", "days[2].day: must be 3, found null");
	}

	@Test
	void reportsMissingDaysMealsAndRecipes() {
		List<PlannedDay> days = new ArrayList<>(valid.days());
		days.set(0, null);
		days.set(1, new PlannedDay(2, Arrays.asList(null, new PlannedMeal(MealType.DINNER, null))));
		assertThat(violations(new MealPlan(days))).containsExactly(
			"days[0]: is missing",
			"days[1].meals[0]: is missing",
			"days[1].meals[1].recipe: is missing",
			"days[1].meals: has no LUNCH");
	}

	@Test
	void requiresEachRequestedMealExactlyOncePerDay() {
		Recipe pasta = valid.days().get(0).meals().get(0).recipe();
		List<PlannedDay> days = new ArrayList<>(valid.days());
		days.set(0, new PlannedDay(1, List.of(new PlannedMeal(MealType.LUNCH, pasta), new PlannedMeal(MealType.LUNCH, pasta),
			new PlannedMeal(MealType.BREAKFAST, pasta), new PlannedMeal(null, pasta))));
		assertThat(violations(new MealPlan(days))).containsExactly(
			"days[0].meals[1].mealType: LUNCH appears more than once on this day",
			"days[0].meals[2].mealType: BREAKFAST was not requested",
			"days[0].meals[3].mealType: is missing",
			"days[0].meals: has no DINNER");
	}

	// Recipe details and the MMF 4 ingredient contract

	@Test
	void requiresANameIngredientsAndSteps() {
		MealPlan plan = withRecipe(valid, 0, 0, r -> new Recipe(" ", r.cuisine(), r.prepMinutes(), r.servings(), null, List.of()));
		assertThat(violations(plan)).containsExactly(
			"days[0].meals[0].recipe.name: must not be blank",
			"days[0].meals[0].recipe.ingredients: must list at least one ingredient",
			"days[0].meals[0].recipe.steps: must list at least one step");
	}

	@Test
	void rejectsBlankSteps() {
		MealPlan plan = withRecipe(valid, 0, 0, r -> new Recipe(r.name(), r.cuisine(), r.prepMinutes(), r.servings(), r.ingredients(),
			Arrays.asList("Boil.", "", null)));
		assertThat(violations(plan)).containsExactly(
			"days[0].meals[0].recipe.steps[1]: must not be blank",
			"days[0].meals[0].recipe.steps[2]: must not be blank");
	}

	@Test
	void checksEveryIngredientLine() {
		MealPlan plan = withRecipe(valid, 4, 1, r -> withIngredients(r, Arrays.asList(
			null,
			new RecipeIngredient("", new BigDecimal("1"), "g"),
			new RecipeIngredient("salt", BigDecimal.ZERO, "pinch"),
			new RecipeIngredient("oil", null, null),
			new RecipeIngredient("rice", new BigDecimal("-1"), "Cup"))));
		String units = "g, kg, ml, l, tsp, tbsp, cup, oz, lb, each";
		assertThat(violations(plan)).containsExactly(
			"days[4].meals[1].recipe.ingredients[0]: is missing",
			"days[4].meals[1].recipe.ingredients[1].name: must not be blank",
			"days[4].meals[1].recipe.ingredients[2].quantity: must be greater than zero, found 0",
			"days[4].meals[1].recipe.ingredients[2].unit: must be one of " + units + ", found pinch",
			"days[4].meals[1].recipe.ingredients[3].quantity: must be greater than zero, found null",
			"days[4].meals[1].recipe.ingredients[3].unit: must be one of " + units + ", found null",
			"days[4].meals[1].recipe.ingredients[4].quantity: must be greater than zero, found -1",
			"days[4].meals[1].recipe.ingredients[4].unit: must be one of " + units + ", found Cup");
	}

	@Test
	void acceptsTheSmallestPositiveQuantity() {
		MealPlan plan = withRecipe(valid, 0, 0, r -> withIngredients(r, List.of(new RecipeIngredient("salt", new BigDecimal("0.000001"), "tsp"))));
		assertThat(violations(plan)).isEmpty();
	}

	// Servings

	@Test
	void requiresTheRequestedServings() {
		Recipe base = valid.days().get(0).meals().get(0).recipe();
		MealPlan plan = withRecipe(withRecipe(valid, 0, 0, r -> recipe(base, 20, 3)), 0, 1, r -> recipe(base, 20, null));
		assertThat(violations(plan)).containsExactly(
			"days[0].meals[0].recipe.servings: must be 2 (the requested servings), found 3",
			"days[0].meals[1].recipe.servings: must be 2 (the requested servings), found null");
	}

	// Prep time

	@Test
	void acceptsPrepTimesFromOneMinuteToTheLimit() {
		Recipe base = valid.days().get(0).meals().get(0).recipe();
		MealPlan plan = withRecipe(withRecipe(valid, 0, 0, r -> recipe(base, 1, 2)), 0, 1, r -> recipe(base, 30, 2));
		assertThat(violations(plan)).isEmpty();
	}

	@Test
	void rejectsPrepTimesOverTheLimitMissingOrBelowOne() {
		Recipe base = valid.days().get(0).meals().get(0).recipe();
		MealPlan plan = withRecipe(withRecipe(withRecipe(valid, 0, 0, r -> recipe(base, 31, 2)),
			0, 1, r -> recipe(base, null, 2)), 1, 0, r -> recipe(base, 0, 2));
		assertThat(violations(plan)).containsExactly(
			"days[0].meals[0].recipe.prepMinutes: is 31 minutes; the limit is 30",
			"days[0].meals[1].recipe.prepMinutes: is missing",
			"days[1].meals[0].recipe.prepMinutes: must be at least 1, found 0");
	}

	// Exclusions

	@Test
	void rejectsExcludedFoodsInIngredientsAndRecipeNames() {
		MealPlan plan = withRecipe(valid, 2, 0, r -> new Recipe("Peanut noodles", r.cuisine(), r.prepMinutes(), r.servings(),
			List.of(new RecipeIngredient("noodle", BigDecimal.ONE, "cup"), new RecipeIngredient("Peanut Butter", BigDecimal.ONE, "tbsp")),
			r.steps()));
		assertThat(violations(plan)).containsExactly(
			"days[2].meals[0].recipe.name: \"Peanut noodles\" matches the exclusion \"peanut\"",
			"days[2].meals[0].recipe.ingredients[1].name: \"Peanut Butter\" matches the exclusion \"peanut\"");
	}

	@Test
	void ignoresExclusionsWhenNoneWereRequested() {
		MealPlanRequest noExclusions = new MealPlanRequest(2, request.mealTypes(), 30, List.of(), List.of());
		MealPlan plan = withRecipe(validFor(noExclusions), 0, 0, r -> withIngredients(r, List.of(new RecipeIngredient("peanut", BigDecimal.ONE, "cup"))));
		assertThat(validator.validate(noExclusions, plan)).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(ints = { 0, 1, 2, 3, 4 })
	void reportsProblemsOnEveryDay(int dayIndex) {
		Recipe base = valid.days().get(0).meals().get(0).recipe();
		MealPlan plan = withRecipe(valid, dayIndex, 1, r -> recipe(base, 45, 2));
		assertThat(violations(plan)).containsExactly("days[%d].meals[1].recipe.prepMinutes: is 45 minutes; the limit is 30".formatted(dayIndex));
	}

	// Strategy: the validator just combines whatever rules it is given.

	@Test
	void combinesTheResultsOfItsRulesInOrder() {
		PlanRule first = (req, plan) -> List.of(new Violation("a", "first"));
		PlanRule none = (req, plan) -> List.of();
		PlanRule second = (req, plan) -> List.of(new Violation("b", "second"), new Violation("c", "third"));
		assertThat(new MealPlanValidator(List.of(first, none, second)).validate(request, valid))
			.extracting(Violation::message).containsExactly("first", "second", "third");
	}

}
