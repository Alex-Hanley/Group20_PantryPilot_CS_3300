package edu.gatech.cs3300.pantrypilot.mealplan;

import java.util.List;
import java.util.Objects;

// A five-day meal plan, as proposed by the AI provider and later saved and approved.
//
// The records in this package are deliberately lenient: they accept missing or null values
// so that a malformed AI response can still be read and then reported precisely by
// MealPlanValidator, instead of failing with a generic parse error.
public record MealPlan(List<PlannedDay> days) {

	public MealPlan {
		days = Lists.orEmpty(days);
	}

	// Every ingredient line in the plan, in day and meal order. Shopping-list reconciliation
	// (MMF 4) reads approved plans through this method.
	public List<RecipeIngredient> ingredients() {
		return days.stream().filter(Objects::nonNull)
			.flatMap(day -> day.meals().stream()).filter(Objects::nonNull)
			.map(PlannedMeal::recipe).filter(Objects::nonNull)
			.flatMap(recipe -> recipe.ingredients().stream()).filter(Objects::nonNull)
			.toList();
	}

}
