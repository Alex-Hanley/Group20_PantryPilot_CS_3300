package edu.gatech.cs3300.pantrypilot.mealplan;

import java.math.BigDecimal;
import java.util.List;

// One ingredient line: the shared contract between meal planning (MMF 3) and shopping-list
// reconciliation (MMF 4). See docs/meal-plan-contract.md.
//
// - name: a generic, singular, lowercase food name ("chicken thigh", not "2 Chicken Thighs").
// - quantity: a positive exact decimal, for the whole recipe.
// - unit: one of UNITS. Keeping the vocabulary closed lets reconciliation convert units it
//   knows and flag the rest, instead of guessing at free text.
public record RecipeIngredient(String name, BigDecimal quantity, String unit) {

	public static final List<String> UNITS = List.of("g", "kg", "ml", "l", "tsp", "tbsp", "cup", "oz", "lb", "each");

}
