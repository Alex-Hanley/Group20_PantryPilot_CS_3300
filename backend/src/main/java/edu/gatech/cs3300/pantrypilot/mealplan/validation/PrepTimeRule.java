package edu.gatech.cs3300.pantrypilot.mealplan.validation;

import java.util.ArrayList;
import java.util.List;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;

// Every recipe states a prep time between 1 minute and the requested limit.
class PrepTimeRule implements PlanRule {

	@Override
	public List<Violation> check(MealPlanRequest request, MealPlan plan) {
		List<Violation> violations = new ArrayList<>();
		for (PlacedRecipe placed : PlacedRecipe.all(plan)) {
			Integer minutes = placed.recipe().prepMinutes();
			if (minutes == null) {
				violations.add(placed.violation("prepMinutes", "is missing"));
			} else if (minutes < 1) {
				violations.add(placed.violation("prepMinutes", "must be at least 1, found %d".formatted(minutes)));
			} else if (minutes > request.maxPrepMinutes()) {
				violations.add(placed.violation("prepMinutes", "is %d minutes; the limit is %d".formatted(minutes, request.maxPrepMinutes())));
			}
		}
		return violations;
	}

}
