package edu.gatech.cs3300.pantrypilot.mealplan.validation;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;
import edu.gatech.cs3300.pantrypilot.mealplan.MealType;
import edu.gatech.cs3300.pantrypilot.mealplan.PlannedDay;
import edu.gatech.cs3300.pantrypilot.mealplan.PlannedMeal;

// Exactly five days, numbered 1 to 5 in order, and each day has exactly one meal of every
// requested type (and no other meals), each with a recipe.
class StructureRule implements PlanRule {

	@Override
	public List<Violation> check(MealPlanRequest request, MealPlan plan) {
		List<Violation> violations = new ArrayList<>();
		if (plan.days().size() != MealPlanRequest.DAYS) {
			violations.add(new Violation("days", "must contain exactly %d days, found %d".formatted(MealPlanRequest.DAYS, plan.days().size())));
		}
		for (int d = 0; d < plan.days().size(); d++) {
			PlannedDay day = plan.days().get(d);
			String path = "days[%d]".formatted(d);
			if (day == null) {
				violations.add(new Violation(path, "is missing"));
				continue;
			}
			if (day.day() == null || day.day() != d + 1) {
				violations.add(new Violation(path + ".day", "must be %d, found %s".formatted(d + 1, day.day())));
			}
			checkMeals(request, day, path, violations);
		}
		return violations;
	}

	private static void checkMeals(MealPlanRequest request, PlannedDay day, String dayPath, List<Violation> violations) {
		Set<MealType> seen = EnumSet.noneOf(MealType.class);
		for (int m = 0; m < day.meals().size(); m++) {
			PlannedMeal meal = day.meals().get(m);
			String path = "%s.meals[%d]".formatted(dayPath, m);
			if (meal == null) {
				violations.add(new Violation(path, "is missing"));
				continue;
			}
			if (meal.mealType() == null) {
				violations.add(new Violation(path + ".mealType", "is missing"));
			} else if (!request.mealTypes().contains(meal.mealType())) {
				violations.add(new Violation(path + ".mealType", "%s was not requested".formatted(meal.mealType())));
			} else if (!seen.add(meal.mealType())) {
				violations.add(new Violation(path + ".mealType", "%s appears more than once on this day".formatted(meal.mealType())));
			}
			if (meal.recipe() == null) {
				violations.add(new Violation(path + ".recipe", "is missing"));
			}
		}
		for (MealType type : request.mealTypes()) {
			if (!seen.contains(type)) {
				violations.add(new Violation(dayPath + ".meals", "has no %s".formatted(type)));
			}
		}
	}

}
