package edu.gatech.cs3300.pantrypilot.inventory;

import java.util.UUID;

// Published after every inventory change (Observer pattern). The inventory code does not
// know who listens: today the activity log does; waste analytics and notifications can
// subscribe later without any change here.
public record InventoryChangedEvent(UUID householdId, UUID actorUserId, UUID itemId, InventoryAction action, String message) {
}
