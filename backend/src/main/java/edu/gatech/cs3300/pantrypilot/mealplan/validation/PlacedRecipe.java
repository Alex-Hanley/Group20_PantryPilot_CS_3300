package edu.gatech.cs3300.pantrypilot.mealplan.validation;

import java.util.ArrayList;
import java.util.List;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.PlannedDay;
import edu.gatech.cs3300.pantrypilot.mealplan.PlannedMeal;
import edu.gatech.cs3300.pantrypilot.mealplan.Recipe;

// A recipe together with its JSON path in the plan, e.g. "days[0].meals[1].recipe".
record PlacedRecipe(String path, Recipe recipe) {

	// Every recipe that is present, skipping null days, meals, and recipes.
	static List<PlacedRecipe> all(MealPlan plan) {
		List<PlacedRecipe> recipes = new ArrayList<>();
		for (int d = 0; d < plan.days().size(); d++) {
			PlannedDay day = plan.days().get(d);
			if (day == null) {
				continue;
			}
			for (int m = 0; m < day.meals().size(); m++) {
				PlannedMeal meal = day.meals().get(m);
				if (meal != null && meal.recipe() != null) {
					recipes.add(new PlacedRecipe("days[%d].meals[%d].recipe".formatted(d, m), meal.recipe()));
				}
			}
		}
		return recipes;
	}

	Violation violation(String field, String message) {
		return new Violation(path + "." + field, message);
	}

}
