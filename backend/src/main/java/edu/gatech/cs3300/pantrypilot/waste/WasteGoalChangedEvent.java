package edu.gatech.cs3300.pantrypilot.waste;

import java.util.UUID;

// Published when a household sets, changes, or removes its monthly waste goal, so the
// activity history can record it (Observer pattern, like InventoryChangedEvent).
public record WasteGoalChangedEvent(UUID householdId, UUID actorUserId, String message) {
}
