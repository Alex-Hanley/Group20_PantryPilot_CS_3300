package edu.gatech.cs3300.pantrypilot.shopping;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.gatech.cs3300.pantrypilot.common.ApiException;
import edu.gatech.cs3300.pantrypilot.household.HouseholdService;
import edu.gatech.cs3300.pantrypilot.inventory.InventoryService;
import edu.gatech.cs3300.pantrypilot.inventory.StockRules;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;
import edu.gatech.cs3300.pantrypilot.mealplan.RecipeIngredient;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.MealPlanValidator;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.Violation;
import edu.gatech.cs3300.pantrypilot.shopping.ShortageCalculator.Shortage;
import edu.gatech.cs3300.pantrypilot.shopping.ShortageCalculator.Stock;

// Stores a household's shopping list and fills it from a validated meal plan. Lines for
// the same ingredient are merged by ShortageCalculator, including unit conversion.
@Service
@Transactional
public class ShoppingListService {

	public record LineDraft(String name, BigDecimal quantity, String unit, LineSource source, String conversionIssue) {
	}

	public record SavedList(ShoppingList list, List<ShoppingLine> lines) {
	}

	private final ShoppingListRepository lists;
	private final ShoppingLineRepository lines;
	private final HouseholdService households;
	private final InventoryService inventory;
	private final MealPlanValidator validator;

	public ShoppingListService(ShoppingListRepository lists, ShoppingLineRepository lines, HouseholdService households,
			InventoryService inventory, MealPlanValidator validator) {
		this.lists = lists;
		this.lines = lines;
		this.households = households;
		this.inventory = inventory;
		this.validator = validator;
	}

	public ShoppingList create(UUID userId) {
		return lists.saveAndFlush(new ShoppingList(households.requireHouseholdId(userId)));
	}

	// Copies the plan's missing ingredients onto a new list, then appends anything the
	// household added by hand. An invalid plan is rejected before a list is saved.
	public SavedList reconcile(UUID userId, MealPlanRequest request, MealPlan plan, List<LineDraft> extras) {
		boolean hasExtras = extras != null && !extras.isEmpty();
		if (plan == null && !hasExtras) {
			throw ApiException.badRequest("Add a meal plan or at least one extra item.");
		}
		if (plan != null) {
			if (request == null) {
				throw ApiException.badRequest("Include the meal-plan request so the plan can be checked.");
			}
			List<Violation> violations = validator.validate(request, plan);
			if (!violations.isEmpty()) {
				throw ApiException.badRequest(violations.stream().map(Violation::toString).collect(Collectors.joining(" ")));
			}
		}
		ShoppingList list = create(userId);
		if (plan != null) {
			List<Stock> stocks = inventory.list(userId, null).stream()
				.map(item -> new Stock(item.getName(), item.getQuantity(), item.getUnit(), null))
				.toList();
			for (Shortage shortage : ShortageCalculator.missing(plan.ingredients(), stocks, LocalDate.now(ZoneOffset.UTC))) {
				addLine(userId, list.getId(), new LineDraft(shortage.name(), shortage.quantity(), shortage.unit(),
					LineSource.PLAN, shortage.conversionIssue()));
			}
		}
		if (hasExtras) {
			for (LineDraft extra : extras) {
				addLine(userId, list.getId(), new LineDraft(extra.name(), extra.quantity(), extra.unit(), LineSource.EXTRA, null));
			}
		}
		return view(userId, list.getId());
	}

	@Transactional(readOnly = true)
	public SavedList latest(UUID userId) {
		UUID householdId = households.requireHouseholdId(userId);
		return lists.findByHouseholdIdOrderByCreatedAtDesc(householdId).stream().findFirst()
			.map(list -> new SavedList(list, lines.findByListIdOrderByPositionAsc(list.getId())))
			.orElse(null);
	}

	@Transactional(readOnly = true)
	public SavedList view(UUID userId, UUID listId) {
		ShoppingList list = find(userId, listId);
		return new SavedList(list, lines.findByListIdOrderByPositionAsc(list.getId()));
	}

	public ShoppingLine addLine(UUID userId, UUID listId, LineDraft draft) {
		ShoppingList list = find(userId, listId);
		String name = normalizeName(draft.name());
		BigDecimal quantity = positive(draft.quantity());
		String unit = normalizeUnit(draft.unit(), draft.source());
		String issue = optional(draft.conversionIssue(), 200, "Describe the conversion problem in 200 characters or fewer.");
		int position = (int) lines.countByListId(list.getId());
		return lines.saveAndFlush(new ShoppingLine(list.getId(), name, quantity, unit, draft.source(), issue, position));
	}

	@Transactional(readOnly = true)
	public List<ShoppingLine> lines(UUID userId, UUID listId) {
		ShoppingList list = find(userId, listId);
		return lines.findByListIdOrderByPositionAsc(list.getId());
	}

	// Applies the checked lines to the pantry in this transaction, then remembers the submission.
	// The same submission id returns the list without adding stock again. A different id is rejected.
	// The id is stored only after every line succeeds, so a failure rolls the stock and the id back.
	public SavedList purchase(UUID userId, UUID listId, String submissionId, List<UUID> lineIds) {
		ShoppingList list = find(userId, listId);
		String id = required(submissionId, 80, "Enter a purchase submission id.");
		if (list.getSubmissionId() != null) {
			if (!list.getSubmissionId().equals(id)) {
				throw ApiException.conflict("This shopping list was already purchased with a different submission.");
			}
			return new SavedList(list, lines.findByListIdOrderByPositionAsc(list.getId()));
		}
		if (lineIds == null || lineIds.isEmpty()) {
			throw ApiException.badRequest("Choose at least one line to purchase.");
		}
		List<ShoppingLine> selected = lines.findByListIdOrderByPositionAsc(list.getId()).stream()
			.filter(line -> lineIds.contains(line.getId()))
			.toList();
		if (selected.size() != new HashSet<>(lineIds).size()) {
			throw ApiException.notFound("One of those lines is not on this shopping list.");
		}
		for (ShoppingLine line : selected) {
			applyPurchase(userId, line);
		}
		list.recordSubmission(id);
		lists.saveAndFlush(list);
		return new SavedList(list, lines.findByListIdOrderByPositionAsc(list.getId()));
	}

	// A matching pantry item with a convertible unit is increased. Otherwise a new item is created.
	private void applyPurchase(UUID userId, ShoppingLine line) {
		var match = inventory.list(userId, null).stream()
			.filter(item -> IngredientNames.normalize(item.getName()).equals(line.getName()))
			.filter(item -> UnitConverter.convert(line.getQuantity(), line.getUnit(), item.getUnit()).issue() == null)
			.findFirst();
		if (match.isPresent()) {
			BigDecimal amount = UnitConverter.convert(line.getQuantity(), line.getUnit(), match.get().getUnit()).quantity();
			inventory.receive(userId, match.get().getId(), amount);
			return;
		}
		inventory.create(userId, new InventoryService.ItemFields(line.getName(), line.getQuantity(), line.getUnit(), "", "Pantry"));
	}

	// Remembers the id of a purchase apply. The same id is a no-op; a different id is rejected
	// so a second purchase cannot hide the first one.
	public ShoppingList recordSubmission(UUID userId, UUID listId, String submissionId) {
		ShoppingList list = find(userId, listId);
		String id = required(submissionId, 80, "Enter a purchase submission id.");
		if (list.getSubmissionId() == null) {
			list.recordSubmission(id);
			return lists.saveAndFlush(list);
		}
		if (!list.getSubmissionId().equals(id)) {
			throw ApiException.conflict("This shopping list was already purchased with a different submission.");
		}
		return list;
	}

	// Another household's list is reported as not found, not forbidden, so ids reveal nothing.
	private ShoppingList find(UUID userId, UUID listId) {
		return lists.findByIdAndHouseholdId(listId, households.requireHouseholdId(userId))
			.orElseThrow(() -> ApiException.notFound("That shopping list is not in your household."));
	}

	private static String normalizeName(String name) {
		String cleaned = IngredientNames.normalize(name);
		if (cleaned.isEmpty() || cleaned.length() > 100) {
			throw ApiException.badRequest("Enter an ingredient name.");
		}
		return cleaned;
	}

	private static BigDecimal positive(BigDecimal quantity) {
		if (quantity == null || quantity.signum() <= 0) {
			throw ApiException.badRequest("Enter a quantity greater than zero.");
		}
		return StockRules.checkQuantity(quantity);
	}

	// Plan lines use the closed meal-plan unit list. Extra lines may use a pantry unit, which
	// reconciliation can still flag later when it cannot convert it.
	private static String normalizeUnit(String unit, LineSource source) {
		if (source == null) {
			throw ApiException.badRequest("Say whether the line came from the plan or was added extra.");
		}
		String cleaned = required(unit, 30, "Enter a unit.").toLowerCase(Locale.ROOT);
		if (source == LineSource.PLAN && !RecipeIngredient.UNITS.contains(cleaned)) {
			throw ApiException.badRequest("Plan ingredients must use one of: " + String.join(", ", RecipeIngredient.UNITS) + ".");
		}
		return cleaned;
	}

	private static String optional(String text, int max, String tooLong) {
		if (text == null || text.isBlank()) {
			return null;
		}
		String cleaned = text.trim().replaceAll("\\s+", " ");
		if (cleaned.length() > max) {
			throw ApiException.badRequest(tooLong);
		}
		return cleaned;
	}

	private static String required(String text, int max, String missing) {
		if (text == null || text.isBlank()) {
			throw ApiException.badRequest(missing);
		}
		String cleaned = text.trim().replaceAll("\\s+", " ");
		if (cleaned.length() > max) {
			throw ApiException.badRequest(missing);
		}
		return cleaned;
	}

}
