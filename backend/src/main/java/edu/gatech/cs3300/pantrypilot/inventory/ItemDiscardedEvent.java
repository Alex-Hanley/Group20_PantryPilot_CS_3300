package edu.gatech.cs3300.pantrypilot.inventory;

import java.math.BigDecimal;
import java.util.UUID;

// Published when food is thrown away, alongside the InventoryChangedEvent for the activity
// history (Observer pattern). It carries the structured facts waste analytics need; the
// item's name, unit, and category are copied as they were at the time. cost is the
// optional estimated value in dollars, rounded to the cent, or null if not recorded.
public record ItemDiscardedEvent(UUID householdId, UUID actorUserId, UUID itemId, String itemName, BigDecimal amount,
		String unit, String category, DiscardReason reason, BigDecimal cost) {
}
