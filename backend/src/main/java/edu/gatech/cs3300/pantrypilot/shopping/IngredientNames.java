package edu.gatech.cs3300.pantrypilot.shopping;

import java.util.Locale;

// The meal-plan contract matches a recipe name to a pantry name by trim, lowercase, and
// collapsed whitespace. "Chicken Thigh" and "chicken thigh" are the same ingredient.
public final class IngredientNames {

	private IngredientNames() {
	}

	public static String normalize(String name) {
		if (name == null) {
			return "";
		}
		return name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
	}

}
