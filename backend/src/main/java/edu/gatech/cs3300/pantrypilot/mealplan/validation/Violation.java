package edu.gatech.cs3300.pantrypilot.mealplan.validation;

// One broken rule in a generated plan. path points at the offending field in the plan's
// JSON, e.g. "days[2].meals[0].recipe.prepMinutes", so the UI can show where the problem is
// and the repair prompt can tell the AI exactly what to fix.
public record Violation(String path, String message) {

	@Override
	public String toString() {
		return path + ": " + message;
	}

}
