package edu.gatech.cs3300.pantrypilot.inventory;

import java.math.BigDecimal;
import java.math.RoundingMode;

import edu.gatech.cs3300.pantrypilot.common.ApiException;

// Quantity rules, kept free of Spring and the database so they can be unit tested directly.
// The messages match the frontend's checks in src/pantry.ts.
public final class StockRules {

	static final int MAX_DECIMALS = 6;
	static final int MAX_WHOLE_DIGITS = 12;
	static final BigDecimal MAX_COST = new BigDecimal("99999999.99");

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
		return take(stock, amount, name, unit, "consume");
	}

	// Throwing food away takes it out of stock with the same rules as eating it.
	public static BigDecimal discard(BigDecimal stock, BigDecimal amount, String name, String unit) {
		return take(stock, amount, name, unit, "discard");
	}

	private static BigDecimal take(BigDecimal stock, BigDecimal amount, String name, String unit, String verb) {
		if (amount == null || amount.signum() <= 0) {
			throw ApiException.badRequest("Enter a positive amount to %s.".formatted(verb));
		}
		checkSize(amount);
		if (amount.compareTo(stock) > 0) {
			throw ApiException.badRequest("Cannot %s more than %s %s of %s.".formatted(verb, format(stock), unit, name));
		}
		return normalize(stock.subtract(amount));
	}

	// An optional estimated cost in dollars: null stays null ("not recorded", not $0);
	// otherwise zero or more, rounded to the cent. Matches checkCost in src/pantry.ts.
	public static BigDecimal checkCost(BigDecimal cost) {
		if (cost == null) {
			return null;
		}
		if (cost.signum() < 0) {
			throw ApiException.badRequest("Enter an estimated cost of zero or more, or leave it blank.");
		}
		BigDecimal cents = cost.setScale(2, RoundingMode.HALF_UP);
		if (cents.compareTo(MAX_COST) > 0) {
			throw ApiException.badRequest("That cost is too large.");
		}
		return cents;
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
