package edu.gatech.cs3300.pantrypilot.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import edu.gatech.cs3300.pantrypilot.common.ApiException;

// White-box tests for the quantity rules: each branch and boundary, no Spring or database.
class StockRulesTests {

	private static BigDecimal d(String value) {
		return new BigDecimal(value);
	}

	@Test
	void consumesUpToTheFullStock() {
		assertThat(StockRules.consume(d("2.5"), d("0.5"), "Rice", "kg")).isEqualByComparingTo("2");
		assertThat(StockRules.consume(d("2.5"), d("2.5"), "Rice", "kg")).isEqualByComparingTo("0");
	}

	@Test
	void rejectsConsumingMoreThanStock() {
		assertThatThrownBy(() -> StockRules.consume(d("2.5"), d("2.51"), "Rice", "kg"))
			.isInstanceOf(ApiException.class)
			.hasMessageContaining("Cannot consume more than 2.5 kg of Rice.");
	}

	@ParameterizedTest
	@ValueSource(strings = { "0", "-1" })
	void rejectsAmountsThatAreNotPositive(String amount) {
		assertThatThrownBy(() -> StockRules.consume(d("2"), d(amount), "Rice", "kg"))
			.hasMessageContaining("Enter a positive amount to consume.");
	}

	@Test
	void rejectsAMissingAmount() {
		assertThatThrownBy(() -> StockRules.consume(d("2"), null, "Rice", "kg"))
			.hasMessageContaining("Enter a positive amount to consume.");
		assertThatThrownBy(() -> StockRules.restore(d("2"), null))
			.hasMessageContaining("Enter a positive amount to restore.");
	}

	// The frontend's open defect D-4: in floating point, 2.3 - 2.2 leaves 0.0999999999999996.
	@Test
	void decimalArithmeticIsExact() {
		BigDecimal left = StockRules.consume(d("2.3"), d("2.2"), "Milk", "L");
		assertThat(left).isEqualByComparingTo("0.1");
		assertThat(StockRules.consume(left, d("0.1"), "Milk", "L")).isEqualByComparingTo("0");
		assertThat(StockRules.restore(d("1"), d("0.14"))).isEqualByComparingTo("1.14");
	}

	@Test
	void limitsDecimalPlacesAndSize() {
		assertThat(StockRules.checkQuantity(d("0.123456"))).isEqualByComparingTo("0.123456");
		assertThat(StockRules.checkQuantity(d("1.5000000"))).isEqualByComparingTo("1.5");
		assertThatThrownBy(() -> StockRules.checkQuantity(d("0.1234567"))).hasMessageContaining("at most 6 decimal places");
		assertThat(StockRules.checkQuantity(d("999999999999"))).isEqualByComparingTo("999999999999");
		assertThatThrownBy(() -> StockRules.checkQuantity(d("1000000000000"))).hasMessageContaining("too large");
		assertThatThrownBy(() -> StockRules.restore(d("999999999999"), d("1"))).hasMessageContaining("too large");
	}

	@Test
	void quantitiesCannotBeNegative() {
		assertThat(StockRules.checkQuantity(d("0"))).isEqualByComparingTo("0");
		assertThatThrownBy(() -> StockRules.checkQuantity(d("-0.01"))).hasMessageContaining("zero or more");
		assertThatThrownBy(() -> StockRules.checkQuantity(null)).hasMessageContaining("zero or more");
	}

	@Test
	void formatsWithoutTrailingZerosOrExponents() {
		assertThat(StockRules.format(d("2.000000"))).isEqualTo("2");
		assertThat(StockRules.format(d("100"))).isEqualTo("100");
		assertThat(StockRules.format(d("0.500"))).isEqualTo("0.5");
	}

	@Test
	void discardingUsesTheSameRulesAsConsumingWithItsOwnWording() {
		assertThat(StockRules.discard(d("2.5"), d("2.5"), "Rice", "kg")).isEqualByComparingTo("0");
		assertThatThrownBy(() -> StockRules.discard(d("2.5"), d("3"), "Rice", "kg"))
			.hasMessageContaining("Cannot discard more than 2.5 kg of Rice.");
		assertThatThrownBy(() -> StockRules.discard(d("2.5"), d("0"), "Rice", "kg"))
			.hasMessageContaining("Enter a positive amount to discard.");
		assertThatThrownBy(() -> StockRules.discard(d("2.5"), null, "Rice", "kg"))
			.hasMessageContaining("Enter a positive amount to discard.");
	}

	@Test
	void aMissingCostStaysNotRecorded() {
		assertThat(StockRules.checkCost(null)).isNull();
	}

	@ParameterizedTest
	@CsvSource({ "0, 0.00", "1.005, 1.01", "2.499, 2.50", "3, 3.00", "99999999.99, 99999999.99" })
	void costsAreRoundedToTheCent(String cost, String expected) {
		assertThat(StockRules.checkCost(d(cost))).isEqualByComparingTo(expected).hasScaleOf(2);
	}

	@Test
	void negativeAndHugeCostsAreRejected() {
		assertThatThrownBy(() -> StockRules.checkCost(d("-0.01")))
			.isInstanceOf(ApiException.class)
			.hasMessageContaining("Enter an estimated cost of zero or more, or leave it blank.");
		assertThatThrownBy(() -> StockRules.checkCost(d("99999999.995")))
			.hasMessageContaining("That cost is too large.");
	}

}
