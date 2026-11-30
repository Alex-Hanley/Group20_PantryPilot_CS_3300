package edu.gatech.cs3300.pantrypilot.mealplan;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

// What the household asks for when it requests a five-day meal plan (MMF 3).
//
// Hard constraints, which every generated plan must satisfy (checked in code, not trusted
// from the AI): servings, meal types, maxPrepMinutes, and exclusions.
// Soft preference, passed to the AI but never enforced: cuisines.
//
// The compact constructor normalizes input before validation runs: lists are never null,
// text is trimmed, blanks are dropped, and duplicates are removed ignoring case.
public record MealPlanRequest(
	@Min(1) @Max(12) int servings,
	@NotEmpty List<MealType> mealTypes,
	@Min(10) @Max(240) int maxPrepMinutes,
	@Size(max = 20) List<@Size(max = 40) String> exclusions,
	@Size(max = 5) List<@Size(max = 30) String> cuisines) {

	// Every plan covers exactly this many days.
	public static final int DAYS = 5;

	public MealPlanRequest {
		mealTypes = mealTypes == null ? null : mealTypes.stream().filter(Objects::nonNull).distinct().sorted().toList();
		exclusions = clean(exclusions);
		cuisines = clean(cuisines);
	}

	private static List<String> clean(List<String> values) {
		List<String> cleaned = new ArrayList<>();
		if (values == null) {
			return List.of();
		}
		for (String value : values) {
			String text = value == null ? "" : value.trim();
			boolean seen = cleaned.stream().anyMatch(existing -> existing.equalsIgnoreCase(text));
			if (!text.isEmpty() && !seen) {
				cleaned.add(text);
			}
		}
		return List.copyOf(cleaned);
	}

	// Exclusions in lowercase, for case-insensitive matching against ingredients.
	public List<String> normalizedExclusions() {
		return exclusions.stream().map(e -> e.toLowerCase(Locale.ROOT)).toList();
	}

}
