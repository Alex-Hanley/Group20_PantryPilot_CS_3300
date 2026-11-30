package edu.gatech.cs3300.pantrypilot.mealplan.ai;

import java.util.List;
import java.util.stream.Collectors;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;
import edu.gatech.cs3300.pantrypilot.mealplan.MealType;
import edu.gatech.cs3300.pantrypilot.mealplan.RecipeIngredient;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.Violation;

// The text sent to the model. Kept separate from the HTTP adapter so the wording can be
// read and tested on its own, and reused by any future provider.
//
// User-entered text (exclusions, cuisines) is quoted as JSON-style strings, so it reads as
// data rather than instructions. Even if a user writes an instruction there, the validator
// still enforces every hard constraint on the result.
final class MealPlanPrompts {

	// Upper bound on violations quoted in a repair prompt, to keep it short.
	static final int MAX_VIOLATIONS_IN_REPAIR = 30;

	static final String SYSTEM = """
		You are the meal-planning assistant for PantryPilot, a shared household pantry app.
		You write practical home-cooking meal plans as JSON that matches the given schema.
		A program checks every plan and rejects it if any hard constraint is broken, so follow
		each hard constraint exactly.""";

	private MealPlanPrompts() {
	}

	static String plan(MealPlanRequest request) {
		String mealTypes = request.mealTypes().stream().map(MealType::name).collect(Collectors.joining(", "));
		String exclusions = request.exclusions().isEmpty()
			? "- No foods are excluded."
			: "- Never use these foods, or anything made from them, in a recipe name or ingredient: %s."
				.formatted(quoted(request.exclusions()));
		String cuisines = request.cuisines().isEmpty()
			? "- No cuisine preference."
			: "- Favor these cuisines: %s.".formatted(quoted(request.cuisines()));
		return """
			Create a %d-day meal plan.

			Hard constraints:
			- Exactly %d days, numbered 1 to %d in order.
			- Each day has exactly one meal of each of these types, and no other meals: %s.
			- Every recipe makes exactly %d servings ("servings": %d). Ingredient quantities are totals for those servings.
			- Every recipe takes at most %d minutes ("prepMinutes" from 1 to %d).
			%s
			- Every recipe has at least one ingredient and at least one step.
			- Ingredient names are generic, singular, and lowercase, for example "chicken thigh" or "rice".
			- Ingredient quantities are positive numbers. Units are one of: %s.

			Preferences (follow when you can):
			%s
			- Avoid repeating a recipe within the plan.""".formatted(
				MealPlanRequest.DAYS, MealPlanRequest.DAYS, MealPlanRequest.DAYS, mealTypes,
				request.servings(), request.servings(), request.maxPrepMinutes(), request.maxPrepMinutes(),
				exclusions, String.join(", ", RecipeIngredient.UNITS), cuisines);
	}

	static String repair(List<Violation> violations) {
		List<Violation> shown = violations.stream().limit(MAX_VIOLATIONS_IN_REPAIR).toList();
		String list = shown.stream().map(v -> "- " + v).collect(Collectors.joining("\n"));
		String more = violations.size() > shown.size()
			? "\n- ...and %d more problems of the same kinds.".formatted(violations.size() - shown.size())
			: "";
		return """
			The checker rejected your previous plan for these reasons:
			%s%s

			Return the complete corrected %d-day plan. Keep what was valid and change only what is needed \
			to satisfy every hard constraint.""".formatted(list, more, MealPlanRequest.DAYS);
	}

	private static String quoted(List<String> values) {
		return values.stream().map(v -> "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\"").collect(Collectors.joining(", "));
	}

}
