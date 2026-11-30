package edu.gatech.cs3300.pantrypilot.shopping;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import edu.gatech.cs3300.pantrypilot.shopping.UnitConverter.Result;

class UnitConverterTests {

	@Test
	void convertsInsideMassAndVolume() {
		assertThat(convert("1000", "g", "kg")).isEqualByComparingTo("1");
		assertThat(convert("1", "lb", "oz")).isEqualByComparingTo("16");
		assertThat(convert("1", "l", "ml")).isEqualByComparingTo("1000");
		assertThat(convert("1", "cup", "tbsp")).isEqualByComparingTo("16");
		assertThat(convert("3", "tsp", "tbsp")).isEqualByComparingTo("1");
	}

	@Test
	void eachConvertsOnlyToEach() {
		assertThat(UnitConverter.convert(new BigDecimal("4"), "each", "each").quantity()).isEqualByComparingTo("4");
		assertThat(UnitConverter.convert(BigDecimal.ONE, "each", "g").issue()).isEqualTo("Cannot convert each to g.");
	}

	@Test
	void massAgainstVolumeAndUnknownUnitsAreUnsupported() {
		assertThat(UnitConverter.convert(BigDecimal.ONE, "g", "ml").issue()).isEqualTo("Cannot convert g to ml.");
		assertThat(UnitConverter.convert(BigDecimal.ONE, "bunch", "cup").issue()).isEqualTo("Cannot convert bunch to cup.");
	}

	private static BigDecimal convert(String quantity, String from, String to) {
		Result result = UnitConverter.convert(new BigDecimal(quantity), from, to);
		assertThat(result.issue()).isNull();
		return result.quantity();
	}

}
