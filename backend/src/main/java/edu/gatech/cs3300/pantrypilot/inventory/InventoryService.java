package edu.gatech.cs3300.pantrypilot.inventory;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.gatech.cs3300.pantrypilot.common.ApiException;
import edu.gatech.cs3300.pantrypilot.household.HouseholdService;

// Inventory rules for MMF 1. Every method works on the caller's own household only, and
// every change publishes an InventoryChangedEvent. Listeners run in the same transaction,
// so a change and its activity entry are saved together or not at all.
@Service
@Transactional
public class InventoryService {

	// bestBy is optional; null means the item is undated.
	public record ItemFields(String name, BigDecimal quantity, String unit, String category, String location,
			LocalDate bestBy) {

		public ItemFields(String name, BigDecimal quantity, String unit, String category, String location) {
			this(name, quantity, unit, category, location, null);
		}
	}

	private final ItemRepository items;
	private final HouseholdService households;
	private final ApplicationEventPublisher events;

	public InventoryService(ItemRepository items, HouseholdService households, ApplicationEventPublisher events) {
		this.items = items;
		this.households = households;
		this.events = events;
	}

	@Transactional(readOnly = true)
	public List<Item> list(UUID userId, String query) {
		List<Item> all = items.findByHouseholdIdOrderByCreatedAtAsc(households.requireHouseholdId(userId));
		if (query == null || query.isBlank()) {
			return all;
		}
		String needle = query.trim().toLowerCase(Locale.ROOT);
		return all.stream()
			.filter(item -> (item.getName() + " " + item.getCategory() + " " + item.getLocation()).toLowerCase(Locale.ROOT).contains(needle))
			.toList();
	}

	public Item create(UUID userId, ItemFields fields) {
		UUID householdId = households.requireHouseholdId(userId);
		Item item = items.saveAndFlush(new Item(householdId, fields.name().trim(), StockRules.checkQuantity(fields.quantity()),
			fields.unit().trim(), clean(fields.category()), fields.location().trim(), fields.bestBy()));
		publish(userId, item, InventoryAction.ADDED, "Added %s: %s %s".formatted(item.getName(), StockRules.format(item.getQuantity()), item.getUnit()));
		return item;
	}

	// expectedVersion is the version the user was editing. If the item has changed since,
	// the edit is rejected instead of silently overwriting the other change.
	public Item update(UUID userId, UUID itemId, ItemFields fields, long expectedVersion) {
		Item item = find(userId, itemId);
		if (!Objects.equals(item.getVersion(), expectedVersion)) {
			throw ApiException.conflict("%s was changed by someone else. Reload to see the latest version.".formatted(item.getName()));
		}
		item.update(fields.name().trim(), StockRules.checkQuantity(fields.quantity()), fields.unit().trim(),
			clean(fields.category()), fields.location().trim(), fields.bestBy());
		items.saveAndFlush(item);
		publish(userId, item, InventoryAction.UPDATED, "Updated %s: %s %s".formatted(item.getName(), StockRules.format(item.getQuantity()), item.getUnit()));
		return item;
	}

	public Item consume(UUID userId, UUID itemId, BigDecimal amount) {
		Item item = find(userId, itemId);
		item.setQuantity(StockRules.consume(item.getQuantity(), amount, item.getName(), item.getUnit()));
		items.saveAndFlush(item);
		publish(userId, item, InventoryAction.CONSUMED, "Consumed %s %s of %s".formatted(StockRules.format(amount), item.getUnit(), item.getName()));
		return item;
	}

	public Item restore(UUID userId, UUID itemId, BigDecimal amount) {
		Item item = find(userId, itemId);
		item.setQuantity(StockRules.restore(item.getQuantity(), amount));
		items.saveAndFlush(item);
		publish(userId, item, InventoryAction.RESTORED, "Restored %s %s of %s".formatted(StockRules.format(amount), item.getUnit(), item.getName()));
		return item;
	}

	// Hides a dated item from the action queue until the given date. The frontend sends the
	// date (tomorrow in the user's time zone), because only the browser knows the local date.
	public Item snooze(UUID userId, UUID itemId, LocalDate until) {
		Item item = find(userId, itemId);
		if (item.getBestBy() == null) {
			throw ApiException.badRequest("Add a best-by date to %s before snoozing it.".formatted(item.getName()));
		}
		item.snoozeUntil(until);
		items.saveAndFlush(item);
		publish(userId, item, InventoryAction.SNOOZED, "Snoozed %s until %s".formatted(item.getName(), until));
		return item;
	}

	// Throws food away: takes the amount out of stock, records it in the activity history,
	// and publishes an ItemDiscardedEvent with the structured facts for waste analytics.
	// Everything runs in this one transaction, so a discard is saved completely or not at all.
	public Item discard(UUID userId, UUID itemId, BigDecimal amount, String reasonCode, BigDecimal cost) {
		Item item = find(userId, itemId);
		DiscardReason reason = DiscardReason.fromCode(reasonCode);
		BigDecimal cents = StockRules.checkCost(cost);
		item.setQuantity(StockRules.discard(item.getQuantity(), amount, item.getName(), item.getUnit()));
		items.saveAndFlush(item);
		BigDecimal discarded = new BigDecimal(StockRules.format(amount));
		publish(userId, item, InventoryAction.DISCARDED, "Discarded %s %s of %s (%s)".formatted(StockRules.format(amount),
			item.getUnit(), item.getName(), reason.label()));
		events.publishEvent(new ItemDiscardedEvent(item.getHouseholdId(), userId, item.getId(), item.getName(), discarded,
			item.getUnit(), item.getCategory(), reason, cents));
		return item;
	}

	public void remove(UUID userId, UUID itemId) {
		Item item = find(userId, itemId);
		items.delete(item);
		items.flush();
		publish(userId, item, InventoryAction.REMOVED, "Removed " + item.getName());
	}

	// An item in another household is reported as not found, not forbidden, so ids from
	// other households reveal nothing.
	private Item find(UUID userId, UUID itemId) {
		return items.findByIdAndHouseholdId(itemId, households.requireHouseholdId(userId))
			.orElseThrow(() -> ApiException.notFound("That item is not in your pantry."));
	}

	private void publish(UUID userId, Item item, InventoryAction action, String message) {
		events.publishEvent(new InventoryChangedEvent(item.getHouseholdId(), userId, item.getId(), action, message));
	}

	private static String clean(String text) {
		return text == null ? "" : text.trim();
	}

}
