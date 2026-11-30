package edu.gatech.cs3300.pantrypilot.shopping;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import edu.gatech.cs3300.pantrypilot.mealplan.RecipeIngredient;
import edu.gatech.cs3300.pantrypilot.shopping.ShortageCalculator.Shortage;
import edu.gatech.cs3300.pantrypilot.shopping.ShortageCalculator.Stock;

class ShortageCalculatorTests {

	private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);

	@Test
	void subtractsSameUnitStockAndKeepsTheShortage() {
		List<Shortage> missing = ShortageCalculator.missing(
			List.of(new RecipeIngredient("rice", new BigDecimal("2"), "cup")),
			List.of(new Stock("rice", new BigDecimal("0.5"), "cup", null)), TODAY);

		assertThat(missing).containsExactly(new Shortage("rice", new BigDecimal("1.5"), "cup", null));
	}

	@Test
	void anExactCoverBuysNothing() {
		List<Shortage> missing = ShortageCalculator.missing(
			List.of(new RecipeIngredient("rice", new BigDecimal("2"), "cup"), new RecipeIngredient("rice", new BigDecimal("1"), "cup")),
			List.of(new Stock("rice", new BigDecimal("3"), "cup", null)), TODAY);

		assertThat(missing).isEmpty();
	}

	@Test
	void namesMatchAfterTrimCaseAndSpacing() {
		List<Shortage> missing = ShortageCalculator.missing(
			List.of(new RecipeIngredient("chicken thigh", BigDecimal.ONE, "lb")),
			List.of(new Stock("  Chicken   Thigh ", BigDecimal.ONE, "LB", null)), TODAY);

		assertThat(missing).isEmpty();
	}

	@Test
	void zeroStockAndExpiredStockAreNotUsable() {
		List<Shortage> missing = ShortageCalculator.missing(
			List.of(new RecipeIngredient("milk", new BigDecimal("1"), "l")),
			List.of(new Stock("milk", BigDecimal.ZERO, "l", null),
				new Stock("milk", new BigDecimal("4"), "l", LocalDate.of(2026, 11, 29))), TODAY);

		assertThat(missing).containsExactly(new Shortage("milk", new BigDecimal("1"), "l", null));
	}

	@Test
	void gramsOfRiceCoverPartOfAKilogram() {
		List<Shortage> missing = ShortageCalculator.missing(
			List.of(new RecipeIngredient("rice", BigDecimal.ONE, "kg")),
			List.of(new Stock("rice", new BigDecimal("500"), "g", null)), TODAY);

		assertThat(missing).containsExactly(new Shortage("rice", new BigDecimal("0.5"), "kg", null));
	}

	@Test
	void anUnsupportedPantryUnitIsFlagged() {
		List<Shortage> missing = ShortageCalculator.missing(
			List.of(new RecipeIngredient("cilantro", BigDecimal.ONE, "cup")),
			List.of(new Stock("cilantro", new BigDecimal("2"), "bunch", null)), TODAY);

		assertThat(missing).singleElement().satisfies(line -> {
			assertThat(line.quantity()).isEqualByComparingTo("1");
			assertThat(line.conversionIssue()).isEqualTo("Cannot convert bunch to cup.");
		});
	}

}
