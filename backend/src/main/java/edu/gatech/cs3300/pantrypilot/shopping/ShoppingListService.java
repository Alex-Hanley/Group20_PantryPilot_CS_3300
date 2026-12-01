package edu.gatech.cs3300.pantrypilot.shopping;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.gatech.cs3300.pantrypilot.common.ApiException;
import edu.gatech.cs3300.pantrypilot.household.HouseholdService;
import edu.gatech.cs3300.pantrypilot.inventory.StockRules;
import edu.gatech.cs3300.pantrypilot.mealplan.RecipeIngredient;

// Stores a household's shopping list. Reconciliation fills the lines later; this service
// only checks that a line is a real quantity in a known shape, and that the list belongs
// to the caller's household.
@Service
@Transactional
public class ShoppingListService {

	public record LineDraft(String name, BigDecimal quantity, String unit, LineSource source, String conversionIssue) {
	}

	private final ShoppingListRepository lists;
	private final ShoppingLineRepository lines;
	private final HouseholdService households;

	public ShoppingListService(ShoppingListRepository lists, ShoppingLineRepository lines, HouseholdService households) {
		this.lists = lists;
		this.lines = lines;
		this.households = households;
	}

	public ShoppingList create(UUID userId) {
		return lists.saveAndFlush(new ShoppingList(households.requireHouseholdId(userId)));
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
		String cleaned = required(name, 100, "Enter an ingredient name.").toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
		if (cleaned.isEmpty()) {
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
