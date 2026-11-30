package edu.gatech.cs3300.pantrypilot.shopping;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

// Converts a quantity between units in the meal-plan list. Mass, volume, and count are
// separate. A unit outside the list, or a mass paired with a volume, is reported instead
// of guessed.
public final class UnitConverter {

	public record Result(BigDecimal quantity, String issue) {
	}

	private static final Map<String, BigDecimal> MASS_IN_GRAMS = Map.of(
		"g", BigDecimal.ONE,
		"kg", new BigDecimal("1000"),
		"oz", new BigDecimal("28.349523125"),
		"lb", new BigDecimal("453.59237"));

	private static final Map<String, BigDecimal> VOLUME_IN_MILLILITRES = Map.of(
		"ml", BigDecimal.ONE,
		"l", new BigDecimal("1000"),
		"tsp", new BigDecimal("4.92892159375"),
		"tbsp", new BigDecimal("14.78676478125"),
		"cup", new BigDecimal("236.5882365"));

	private UnitConverter() {
	}

	public static Result convert(BigDecimal quantity, String from, String to) {
		String source = unit(from);
		String target = unit(to);
		if (quantity == null || source.isEmpty() || target.isEmpty()) {
			return new Result(null, "Cannot convert %s to %s.".formatted(blank(source), blank(target)));
		}
		if (source.equals(target)) {
			return new Result(quantity, null);
		}
		if ("each".equals(source) || "each".equals(target)) {
			return unsupported(source, target);
		}
		BigDecimal sourceFactor = factor(source);
		BigDecimal targetFactor = factor(target);
		if (sourceFactor == null || targetFactor == null || !sameFamily(source, target)) {
			return unsupported(source, target);
		}
		BigDecimal converted = quantity.multiply(sourceFactor).divide(targetFactor, 6, RoundingMode.HALF_UP).stripTrailingZeros();
		if (converted.scale() < 0) {
			converted = converted.setScale(0);
		}
		return new Result(converted, null);
	}

	private static Result unsupported(String from, String to) {
		return new Result(null, "Cannot convert %s to %s.".formatted(from, to));
	}

	private static boolean sameFamily(String from, String to) {
		return (MASS_IN_GRAMS.containsKey(from) && MASS_IN_GRAMS.containsKey(to))
			|| (VOLUME_IN_MILLILITRES.containsKey(from) && VOLUME_IN_MILLILITRES.containsKey(to));
	}

	private static BigDecimal factor(String unit) {
		if (MASS_IN_GRAMS.containsKey(unit)) {
			return MASS_IN_GRAMS.get(unit);
		}
		return VOLUME_IN_MILLILITRES.get(unit);
	}

	private static String unit(String value) {
		return value == null ? "" : value.trim().toLowerCase();
	}

	private static String blank(String unit) {
		return unit.isEmpty() ? "that unit" : unit;
	}

}
