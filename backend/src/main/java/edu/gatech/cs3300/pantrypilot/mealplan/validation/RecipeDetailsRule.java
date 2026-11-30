package edu.gatech.cs3300.pantrypilot.mealplan.validation;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;
import edu.gatech.cs3300.pantrypilot.mealplan.Recipe;
import edu.gatech.cs3300.pantrypilot.mealplan.RecipeIngredient;

// Every recipe is usable and every ingredient line meets the MMF 4 contract: a name, at
// least one ingredient and one step, positive quantities, and a unit from the closed list.
class RecipeDetailsRule implements PlanRule {

	@Override
	public List<Violation> check(MealPlanRequest request, MealPlan plan) {
		List<Violation> violations = new ArrayList<>();
		for (PlacedRecipe placed : PlacedRecipe.all(plan)) {
			Recipe recipe = placed.recipe();
			if (isBlank(recipe.name())) {
				violations.add(placed.violation("name", "must not be blank"));
			}
			if (recipe.ingredients().isEmpty()) {
				violations.add(placed.violation("ingredients", "must list at least one ingredient"));
			}
			for (int i = 0; i < recipe.ingredients().size(); i++) {
				checkIngredient(placed, i, recipe.ingredients().get(i), violations);
			}
			if (recipe.steps().isEmpty()) {
				violations.add(placed.violation("steps", "must list at least one step"));
			}
			for (int s = 0; s < recipe.steps().size(); s++) {
				if (isBlank(recipe.steps().get(s))) {
					violations.add(placed.violation("steps[%d]".formatted(s), "must not be blank"));
				}
			}
		}
		return violations;
	}

	private static void checkIngredient(PlacedRecipe placed, int index, RecipeIngredient ingredient, List<Violation> violations) {
		String field = "ingredients[%d]".formatted(index);
		if (ingredient == null) {
			violations.add(placed.violation(field, "is missing"));
			return;
		}
		if (isBlank(ingredient.name())) {
			violations.add(placed.violation(field + ".name", "must not be blank"));
		}
		if (ingredient.quantity() == null || ingredient.quantity().compareTo(BigDecimal.ZERO) <= 0) {
			violations.add(placed.violation(field + ".quantity", "must be greater than zero, found %s".formatted(ingredient.quantity())));
		}
		// List.of(...).contains(null) throws, so a missing unit is checked first.
		if (ingredient.unit() == null || !RecipeIngredient.UNITS.contains(ingredient.unit())) {
			violations.add(placed.violation(field + ".unit", "must be one of %s, found %s"
				.formatted(String.join(", ", RecipeIngredient.UNITS), ingredient.unit())));
		}
	}

	private static boolean isBlank(String text) {
		return text == null || text.isBlank();
	}

}
