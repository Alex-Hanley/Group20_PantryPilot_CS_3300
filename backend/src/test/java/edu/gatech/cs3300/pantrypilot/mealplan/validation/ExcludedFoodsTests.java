package edu.gatech.cs3300.pantrypilot.mealplan.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// Exclusion matching: whole words, plurals, case, punctuation, and dietary categories.
class ExcludedFoodsTests {

	@ParameterizedTest(name = "exclusion \"{0}\" matches \"{1}\"")
	@CsvSource({
		"egg, egg",
		"egg, Eggs",
		"egg, egg yolk",
		"egg, hard-boiled egg",
		"peanut, peanut butter",
		"peanuts, peanut butter",
		"Peanut, PEANUTS",
		"tomatoes, tomato",
		"tomato, tomatoes",
		"soy sauce, low-sodium soy  sauce",
		"dairy, whole milk",
		"dairy, parmesan cheese",
		"shellfish, shrimp",
		"nuts, walnuts",
		"tree nut, almond flour",
		"gluten, all-purpose flour",
		"meat, chicken thigh",
		"pork, bacon",
	})
	void matches(String exclusion, String text) {
		assertThat(new ExcludedFoods(List.of(exclusion)).match(text)).contains(exclusion);
	}

	@ParameterizedTest(name = "exclusion \"{0}\" does not match \"{1}\"")
	@CsvSource({
		"egg, eggplant",
		"egg, veggie broth",
		"ham, graham cracker",
		"ham, champagne vinegar",
		"nut, peanut",
		"nut, nutmeg",
		"rice, licorice",
		"corn, peppercorn",
		"meat, tofu",
		"dairy, oat drink",
	})
	void doesNotMatch(String exclusion, String text) {
		assertThat(new ExcludedFoods(List.of(exclusion)).match(text)).isEmpty();
	}

	@ParameterizedTest(name = "nothing matches {0}")
	@CsvSource(nullValues = "null", value = { "null", "''" })
	void handlesMissingText(String text) {
		assertThat(new ExcludedFoods(List.of("egg")).match(text)).isEmpty();
	}

	@ParameterizedTest(name = "reports \"{1}\" for \"{0}\"")
	@CsvSource({ "shrimp fried rice, shellfish", "fried rice, rice" })
	void reportsTheFirstExclusionThatMatches(String text, String expected) {
		assertThat(new ExcludedFoods(List.of("shellfish", "rice")).match(text)).contains(expected);
	}

}
