package edu.gatech.cs3300.pantrypilot.mealplan;

import java.util.List;

// One day of a plan. day is 1 to MealPlanRequest.DAYS (null if the AI left it out).
public record PlannedDay(Integer day, List<PlannedMeal> meals) {

	public PlannedDay {
		meals = Lists.orEmpty(meals);
	}

}
