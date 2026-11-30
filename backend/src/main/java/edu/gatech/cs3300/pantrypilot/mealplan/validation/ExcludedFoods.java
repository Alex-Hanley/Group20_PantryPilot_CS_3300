package edu.gatech.cs3300.pantrypilot.mealplan.validation;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

// Decides whether a recipe or ingredient name mentions an excluded food.
//
// Matching is deterministic and deliberately conservative:
// - Whole words only, ignoring case, with an optional plural "s"/"es": "egg" matches
//   "Eggs" and "egg yolk" but not "eggplant".
// - A plural exclusion also matches its singular: "peanuts" matches "peanut butter".
// - A few common dietary categories expand to their member foods ("dairy" also excludes
//   milk, cheese, butter, ...). A false positive only costs a repair attempt; a false
//   negative could put an allergen on someone's plate, so the lists err toward matching.
//
// Known limit: foods not named literally and not in a category below (for example "fish"
// does not cover "salmon") are left to the AI prompt, and are listed in the release notes.
final class ExcludedFoods {

	static final Map<String, List<String>> CATEGORIES = Map.of(
		"dairy", List.of("milk", "cheese", "butter", "cream", "yogurt", "ghee", "whey"),
		"gluten", List.of("wheat", "flour", "bread", "pasta", "spaghetti", "noodle", "barley", "rye", "couscous", "tortilla"),
		"shellfish", List.of("shrimp", "prawn", "crab", "lobster", "clam", "mussel", "oyster", "scallop"),
		"nut", List.of("almond", "walnut", "pecan", "cashew", "pistachio", "hazelnut", "macadamia"),
		"tree nut", List.of("almond", "walnut", "pecan", "cashew", "pistachio", "hazelnut", "macadamia"),
		"meat", List.of("beef", "pork", "chicken", "turkey", "lamb", "veal", "bacon", "ham", "sausage"),
		"pork", List.of("bacon", "ham", "sausage", "prosciutto"));

	private record Term(String exclusion, Pattern pattern) {
	}

	private final List<Term> terms = new ArrayList<>();

	ExcludedFoods(List<String> exclusions) {
		for (String exclusion : exclusions) {
			Set<String> words = new LinkedHashSet<>();
			for (String form : forms(normalize(exclusion))) {
				words.add(form);
				words.addAll(CATEGORIES.getOrDefault(form, List.of()));
			}
			words.stream().filter(word -> !word.isEmpty())
				.forEach(word -> terms.add(new Term(exclusion, wholeWord(word))));
		}
	}

	// The exclusion that text matches, if any.
	Optional<String> match(String text) {
		if (text == null) {
			return Optional.empty();
		}
		String normalized = normalize(text);
		return terms.stream().filter(term -> term.pattern().matcher(normalized).find()).map(Term::exclusion).findFirst();
	}

	// The word as typed plus likely singular forms: "tomatoes" -> tomatoes, tomato, tomatoe.
	private static List<String> forms(String word) {
		List<String> forms = new ArrayList<>(List.of(word));
		if (word.endsWith("es") && word.length() > 3) {
			forms.add(word.substring(0, word.length() - 2));
		}
		if (word.endsWith("s") && word.length() > 2) {
			forms.add(word.substring(0, word.length() - 1));
		}
		return forms;
	}

	private static Pattern wholeWord(String word) {
		return Pattern.compile("(?<![a-z])" + Pattern.quote(word) + "(?:s|es)?(?![a-z])");
	}

	private static String normalize(String text) {
		return text.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
	}

}
