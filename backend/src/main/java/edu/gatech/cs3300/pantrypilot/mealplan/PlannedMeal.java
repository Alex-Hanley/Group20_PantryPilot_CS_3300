package edu.gatech.cs3300.pantrypilot.mealplan;

// One meal slot in a day and the recipe chosen for it.
public record PlannedMeal(MealType mealType, Recipe recipe) {
}
