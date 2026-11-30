package edu.gatech.cs3300.pantrypilot.mealplan;

import java.util.List;

// A recipe in a plan. Ingredient quantities are totals for the whole recipe at the
// requested number of servings, so a shopping list can add them up directly.
public record Recipe(String name, String cuisine, Integer prepMinutes, Integer servings,
		List<RecipeIngredient> ingredients, List<String> steps) {

	public Recipe {
		ingredients = Lists.orEmpty(ingredients);
		steps = Lists.orEmpty(steps);
	}

}
