package edu.gatech.cs3300.pantrypilot.mealplan;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

// Test fixtures: requests and plans that satisfy every hard constraint, plus a way to break
// exactly one recipe so each test changes only what it is about.
public final class TestPlans {

	private TestPlans() {
	}

	public static MealPlanRequest request() {
		return new MealPlanRequest(2, List.of(MealType.LUNCH, MealType.DINNER), 30, List.of("peanut"), List.of("Italian"));
	}

	public static Recipe recipe(String name, int servings) {
		return new Recipe(name, "Italian", 20, servings,
			List.of(new RecipeIngredient("spaghetti", new BigDecimal("200"), "g"),
				new RecipeIngredient("tomato", new BigDecimal("3"), "each")),
			List.of("Boil the pasta.", "Add the sauce."));
	}

	// A valid plan for the request: one recipe per requested meal on each of the 5 days.
	public static MealPlan validFor(MealPlanRequest request) {
		List<PlannedDay> days = new ArrayList<>();
		for (int day = 1; day <= MealPlanRequest.DAYS; day++) {
			List<PlannedMeal> meals = new ArrayList<>();
			for (MealType type : request.mealTypes()) {
				meals.add(new PlannedMeal(type, recipe("Pasta %d %s".formatted(day, type), request.servings())));
			}
			days.add(new PlannedDay(day, meals));
		}
		return new MealPlan(days);
	}

	// The plan with the recipe at (dayIndex, mealIndex) replaced by change(recipe).
	public static MealPlan withRecipe(MealPlan plan, int dayIndex, int mealIndex, UnaryOperator<Recipe> change) {
		List<PlannedDay> days = new ArrayList<>(plan.days());
		PlannedDay day = days.get(dayIndex);
		List<PlannedMeal> meals = new ArrayList<>(day.meals());
		PlannedMeal meal = meals.get(mealIndex);
		meals.set(mealIndex, new PlannedMeal(meal.mealType(), change.apply(meal.recipe())));
		days.set(dayIndex, new PlannedDay(day.day(), meals));
		return new MealPlan(days);
	}

	public static Recipe withIngredients(Recipe recipe, List<RecipeIngredient> ingredients) {
		return new Recipe(recipe.name(), recipe.cuisine(), recipe.prepMinutes(), recipe.servings(), ingredients, recipe.steps());
	}

}
