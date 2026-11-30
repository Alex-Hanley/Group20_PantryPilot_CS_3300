package edu.gatech.cs3300.pantrypilot.shopping;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import edu.gatech.cs3300.pantrypilot.mealplan.RecipeIngredient;

// What is still needed after usable pantry stock is subtracted from a meal plan.
// Same-unit stock is subtracted here. A different unit is left unresolved until
// UnitConverter can turn it into the recipe's unit.
public final class ShortageCalculator {

	public record Stock(String name, BigDecimal quantity, String unit, LocalDate bestBy) {
	}

	public record Shortage(String name, BigDecimal quantity, String unit, String conversionIssue) {
	}

	private ShortageCalculator() {
	}

	public static List<Shortage> missing(List<RecipeIngredient> ingredients, List<Stock> pantry, LocalDate today) {
		Map<String, Need> needs = new LinkedHashMap<>();
		if (ingredients != null) {
			for (RecipeIngredient ingredient : ingredients) {
				if (ingredient == null || ingredient.quantity() == null || ingredient.unit() == null) {
					continue;
				}
				String name = IngredientNames.normalize(ingredient.name());
				if (name.isEmpty()) {
					continue;
				}
				String unit = ingredient.unit().trim().toLowerCase();
				needs.computeIfAbsent(name + "\n" + unit, key -> new Need(name, unit)).quantity = needs
					.get(name + "\n" + unit).quantity.add(ingredient.quantity());
			}
		}
		List<Stock> usable = usable(pantry, today);
		List<Shortage> shortages = new ArrayList<>();
		for (Need need : needs.values()) {
			BigDecimal covered = BigDecimal.ZERO;
			boolean otherUnit = false;
			String other = null;
			for (Stock stock : usable) {
				if (!need.name.equals(IngredientNames.normalize(stock.name())) || stock.quantity() == null) {
					continue;
				}
				BigDecimal amount = usableAmount(stock.quantity(), stock.unit(), need.unit);
				if (amount == null) {
					otherUnit = true;
					other = stock.unit();
					continue;
				}
				covered = covered.add(amount);
			}
			BigDecimal remaining = need.quantity.subtract(covered);
			if (remaining.signum() <= 0) {
				continue;
			}
			String issue = otherUnit && covered.signum() == 0
				? "Cannot convert %s to %s.".formatted(other == null ? "that unit" : other.trim().toLowerCase(), need.unit)
				: null;
			shortages.add(new Shortage(need.name, remaining, need.unit, issue));
		}
		return List.copyOf(shortages);
	}

	// Same unit only. UnitConverter replaces this once conversions exist.
	static BigDecimal usableAmount(BigDecimal quantity, String from, String to) {
		if (from == null || to == null || !from.trim().equalsIgnoreCase(to.trim())) {
			return null;
		}
		return quantity;
	}

	private static List<Stock> usable(List<Stock> pantry, LocalDate today) {
		if (pantry == null) {
			return List.of();
		}
		return pantry.stream().filter(stock -> stock != null && stock.quantity() != null && stock.quantity().signum() > 0
			&& (stock.bestBy() == null || today == null || !stock.bestBy().isBefore(today))).toList();
	}

	private static final class Need {
		private final String name;
		private final String unit;
		private BigDecimal quantity = BigDecimal.ZERO;

		private Need(String name, String unit) {
			this.name = name;
			this.unit = unit;
		}
	}

}
