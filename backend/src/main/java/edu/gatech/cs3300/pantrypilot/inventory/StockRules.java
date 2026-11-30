package edu.gatech.cs3300.pantrypilot.inventory;

import java.math.BigDecimal;

import edu.gatech.cs3300.pantrypilot.common.ApiException;

// Quantity rules, kept free of Spring and the database so they can be unit tested directly.
// The messages match the frontend's checks in src/pantry.ts.
public final class StockRules {

	static final int MAX_DECIMALS = 6;
	static final int MAX_WHOLE_DIGITS = 12;

	private StockRules() {
	}

	// A valid stored quantity: zero or more, at most 6 decimal places and 12 whole digits.
	public static BigDecimal checkQuantity(BigDecimal quantity) {
		if (quantity == null || quantity.signum() < 0) {
			throw ApiException.badRequest("Enter a quantity of zero or more.");
		}
		return checkSize(quantity);
	}

	public static BigDecimal consume(BigDecimal stock, BigDecimal amount, String name, String unit) {
		if (amount == null || amount.signum() <= 0) {
			throw ApiException.badRequest("Enter a positive amount to consume.");
		}
		checkSize(amount);
		if (amount.compareTo(stock) > 0) {
			throw ApiException.badRequest("Cannot consume more than %s %s of %s.".formatted(format(stock), unit, name));
		}
		return normalize(stock.subtract(amount));
	}

	public static BigDecimal restore(BigDecimal stock, BigDecimal amount) {
		if (amount == null || amount.signum() <= 0) {
			throw ApiException.badRequest("Enter a positive amount to restore.");
		}
		return checkSize(stock.add(checkSize(amount)));
	}

	// Plain text for messages: 2 not 2.000000, 0.5 not 5E-1.
	public static String format(BigDecimal quantity) {
		return normalize(quantity).toPlainString();
	}

	private static BigDecimal checkSize(BigDecimal quantity) {
		BigDecimal normalized = normalize(quantity);
		if (normalized.scale() > MAX_DECIMALS) {
			throw ApiException.badRequest("Use at most " + MAX_DECIMALS + " decimal places.");
		}
		if (normalized.precision() - normalized.scale() > MAX_WHOLE_DIGITS) {
			throw ApiException.badRequest("That quantity is too large.");
		}
		return normalized;
	}

	private static BigDecimal normalize(BigDecimal quantity) {
		BigDecimal stripped = quantity.stripTrailingZeros();
		return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
	}

}
