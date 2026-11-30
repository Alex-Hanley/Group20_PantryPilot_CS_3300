package edu.gatech.cs3300.pantrypilot.mealplan.validation;

import java.util.ArrayList;
import java.util.List;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;
import edu.gatech.cs3300.pantrypilot.mealplan.RecipeIngredient;

// No recipe name or ingredient name mentions an excluded food (see ExcludedFoods).
class ExclusionRule implements PlanRule {

	@Override
	public List<Violation> check(MealPlanRequest request, MealPlan plan) {
		List<Violation> violations = new ArrayList<>();
		if (request.exclusions().isEmpty()) {
			return violations;
		}
		ExcludedFoods excluded = new ExcludedFoods(request.exclusions());
		for (PlacedRecipe placed : PlacedRecipe.all(plan)) {
			excluded.match(placed.recipe().name()).ifPresent(exclusion ->
				violations.add(placed.violation("name", message(placed.recipe().name(), exclusion))));
			List<RecipeIngredient> ingredients = placed.recipe().ingredients();
			for (int i = 0; i < ingredients.size(); i++) {
				RecipeIngredient ingredient = ingredients.get(i);
				if (ingredient == null) {
					continue;
				}
				String field = "ingredients[%d].name".formatted(i);
				excluded.match(ingredient.name()).ifPresent(exclusion ->
					violations.add(placed.violation(field, message(ingredient.name(), exclusion))));
			}
		}
		return violations;
	}

	private static String message(String text, String exclusion) {
		return "\"%s\" matches the exclusion \"%s\"".formatted(text, exclusion);
	}

}
