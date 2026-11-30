package edu.gatech.cs3300.pantrypilot.shopping;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import edu.gatech.cs3300.pantrypilot.mealplan.RecipeIngredient;

// What is still needed after usable pantry stock is subtracted from a meal plan.
// Quantities for one ingredient are added after unit conversion. A pantry unit that
// cannot be converted is flagged and left for the household to resolve.
public final class ShortageCalculator {

	public record Stock(String name, BigDecimal quantity, String unit, LocalDate bestBy) {
	}

	public record Shortage(String name, BigDecimal quantity, String unit, String conversionIssue) {
	}

	private ShortageCalculator() {
	}

	public static List<Shortage> missing(List<RecipeIngredient> ingredients, List<Stock> pantry, LocalDate today) {
		Map<String, List<RecipeIngredient>> byName = new LinkedHashMap<>();
		if (ingredients != null) {
			for (RecipeIngredient ingredient : ingredients) {
				if (ingredient == null || ingredient.quantity() == null) {
					continue;
				}
				String name = IngredientNames.normalize(ingredient.name());
				if (!name.isEmpty()) {
					byName.computeIfAbsent(name, key -> new ArrayList<>()).add(ingredient);
				}
			}
		}
		List<Stock> usable = usable(pantry, today);
		List<Shortage> shortages = new ArrayList<>();
		for (Map.Entry<String, List<RecipeIngredient>> entry : byName.entrySet()) {
			String name = entry.getKey();
			String target = entry.getValue().getFirst().unit() == null ? "" : entry.getValue().getFirst().unit().trim().toLowerCase();
			BigDecimal total = BigDecimal.ZERO;
			for (RecipeIngredient ingredient : entry.getValue()) {
				UnitConverter.Result converted = UnitConverter.convert(ingredient.quantity(), ingredient.unit(), target);
				if (converted.issue() != null) {
					shortages.add(new Shortage(name, ingredient.quantity(), ingredient.unit(), converted.issue()));
				} else {
					total = total.add(converted.quantity());
				}
			}
			BigDecimal covered = BigDecimal.ZERO;
			String blocked = null;
			for (Stock stock : usable) {
				if (!name.equals(IngredientNames.normalize(stock.name()))) {
					continue;
				}
				UnitConverter.Result converted = UnitConverter.convert(stock.quantity(), stock.unit(), target);
				if (converted.issue() != null) {
					blocked = converted.issue();
					continue;
				}
				covered = covered.add(converted.quantity());
			}
			BigDecimal remaining = total.subtract(covered);
			if (remaining.signum() > 0) {
				shortages.add(new Shortage(name, remaining, target, covered.signum() == 0 ? blocked : null));
			}
		}
		return List.copyOf(shortages);
	}

	private static List<Stock> usable(List<Stock> pantry, LocalDate today) {
		if (pantry == null) {
			return List.of();
		}
		return pantry.stream().filter(stock -> stock != null && stock.quantity() != null && stock.quantity().signum() > 0
			&& (stock.bestBy() == null || today == null || !stock.bestBy().isBefore(today))).toList();
	}

}
