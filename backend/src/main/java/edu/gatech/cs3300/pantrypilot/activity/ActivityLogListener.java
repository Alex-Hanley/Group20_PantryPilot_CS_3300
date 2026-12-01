package edu.gatech.cs3300.pantrypilot.activity;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import edu.gatech.cs3300.pantrypilot.inventory.InventoryChangedEvent;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanChangedEvent;
import edu.gatech.cs3300.pantrypilot.waste.WasteGoalChangedEvent;

// Observer: subscribes to inventory, waste-goal, and meal-plan changes and records each one in the household's history.
// A plain @EventListener runs synchronously inside the publisher's transaction, so if the
// history entry fails to save, the change itself is rolled back too (and vice versa).
@Component
class ActivityLogListener {

	private final ActivityRepository activity;

	ActivityLogListener(ActivityRepository activity) {
		this.activity = activity;
	}

	@EventListener
	void onInventoryChanged(InventoryChangedEvent event) {
		activity.save(new ActivityEvent(event.householdId(), event.actorUserId(), event.itemId(),
			event.action().name(), event.message()));
	}

	@EventListener
	void onWasteGoalChanged(WasteGoalChangedEvent event) {
		activity.save(new ActivityEvent(event.householdId(), event.actorUserId(), null, "WASTE_GOAL", event.message()));
	}

	// Meal-plan changes have no item, so item_id stays null.
	@EventListener
	void onMealPlanChanged(MealPlanChangedEvent event) {
		activity.save(new ActivityEvent(event.householdId(), event.actorUserId(), null,
			event.action().name(), event.message()));
	}

}
