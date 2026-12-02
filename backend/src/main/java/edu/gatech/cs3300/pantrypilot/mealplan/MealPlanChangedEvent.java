package edu.gatech.cs3300.pantrypilot.mealplan;

import java.util.UUID;

// Published when a plan is drafted, approved, or discarded (Observer pattern, like
// InventoryChangedEvent). The activity log subscribes so the household sees who did what.
public record MealPlanChangedEvent(UUID householdId, UUID actorUserId, UUID planId, Action action, String message) {

	public enum Action {
		PLAN_DRAFTED, PLAN_APPROVED, PLAN_DISCARDED
	}

}
