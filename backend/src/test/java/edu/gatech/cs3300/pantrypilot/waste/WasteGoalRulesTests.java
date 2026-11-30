package edu.gatech.cs3300.pantrypilot.waste;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import edu.gatech.cs3300.pantrypilot.common.ApiException;

// White-box tests for the goal limit rules and the dollar format used in the history.
class WasteGoalRulesTests {

	@ParameterizedTest
	@CsvSource({ "0, 0.00", "25, 25.00", "12.345, 12.35", "99999999.99, 99999999.99" })
	void limitsAreRoundedToTheCent(String limit, String expected) {
		assertThat(WasteService.checkLimit(new BigDecimal(limit))).isEqualByComparingTo(expected).hasScaleOf(2);
	}

	@Test
	void missingNegativeAndHugeLimitsAreRejected() {
		assertThatThrownBy(() -> WasteService.checkLimit(null))
			.isInstanceOf(ApiException.class).hasMessageContaining("Enter a monthly limit of zero dollars or more.");
		assertThatThrownBy(() -> WasteService.checkLimit(new BigDecimal("-0.01")))
			.hasMessageContaining("Enter a monthly limit of zero dollars or more.");
		assertThatThrownBy(() -> WasteService.checkLimit(new BigDecimal("100000000")))
			.hasMessageContaining("That monthly limit is too large.");
	}

	@Test
	void dollarsAreFormattedLikeTheFrontend() {
		assertThat(WasteService.dollars(new BigDecimal("25.00"))).isEqualTo("$25.00");
		assertThat(WasteService.dollars(new BigDecimal("1234.50"))).isEqualTo("$1,234.50");
	}

}
