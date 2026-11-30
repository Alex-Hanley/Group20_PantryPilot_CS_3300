package edu.gatech.cs3300.pantrypilot.mealplan.validation;

import java.util.List;
import java.util.Objects;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;

// Every recipe makes exactly the requested number of servings, so ingredient quantities
// are already scaled for the household.
class ServingsRule implements PlanRule {

	@Override
	public List<Violation> check(MealPlanRequest request, MealPlan plan) {
		return PlacedRecipe.all(plan).stream()
			.filter(placed -> !Objects.equals(placed.recipe().servings(), request.servings()))
			.map(placed -> placed.violation("servings", "must be %d (the requested servings), found %s"
				.formatted(request.servings(), placed.recipe().servings())))
			.toList();
	}

}
