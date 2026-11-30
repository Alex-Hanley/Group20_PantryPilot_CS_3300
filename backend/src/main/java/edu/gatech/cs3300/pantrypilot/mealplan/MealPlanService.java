package edu.gatech.cs3300.pantrypilot.mealplan;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.gatech.cs3300.pantrypilot.common.ApiException;
import edu.gatech.cs3300.pantrypilot.household.HouseholdService;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanChangedEvent.Action;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.MealPlanValidator;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.Violation;
import tools.jackson.databind.json.JsonMapper;

// Saved meal plans for the caller's household: drafts, explicit approval, and the one way
// other features (shopping-list reconciliation, MMF 4) read a plan: requireApproved.
//
// As in InventoryService, the household always comes from the membership table, and a plan
// in another household is reported as not found.
@Service
@Transactional
public class MealPlanService {

	// A plan with its decoded request and content.
	public record SavedPlan(StoredMealPlan stored, MealPlanRequest request, MealPlan plan) {
	}

	private final MealPlanRepository plans;
	private final HouseholdService households;
	private final MealPlanValidator validator;
	private final JsonMapper json;
	private final ApplicationEventPublisher events;

	public MealPlanService(MealPlanRepository plans, HouseholdService households, MealPlanValidator validator, JsonMapper json,
			ApplicationEventPublisher events) {
		this.plans = plans;
		this.households = households;
		this.validator = validator;
		this.json = json;
		this.events = events;
	}

	// Saves a plan that already passed validation as a DRAFT. It is checked again here so
	// that nothing invalid can be stored, whoever calls this.
	public SavedPlan saveDraft(UUID userId, MealPlanRequest request, MealPlan plan) {
		UUID householdId = households.requireHouseholdId(userId);
		requireValid(request, plan, "Only a plan that meets every constraint can be saved.");
		StoredMealPlan stored = plans.saveAndFlush(new StoredMealPlan(householdId, userId,
			json.writeValueAsString(request), json.writeValueAsString(plan)));
		publish(userId, stored, Action.PLAN_DRAFTED, "Drafted " + describe(request));
		return decode(stored);
	}

	@Transactional(readOnly = true)
	public List<SavedPlan> list(UUID userId, MealPlanStatus status) {
		UUID householdId = households.requireHouseholdId(userId);
		List<StoredMealPlan> found = status == null
			? plans.findByHouseholdIdOrderByCreatedAtDesc(householdId)
			: plans.findByHouseholdIdAndStatusOrderByCreatedAtDesc(householdId, status);
		return found.stream().map(this::decode).toList();
	}

	@Transactional(readOnly = true)
	public SavedPlan get(UUID userId, UUID planId) {
		return decode(find(userId, planId));
	}

	// expectedVersion is the version the user was looking at. If someone else approved or
	// discarded the plan since, the approval is rejected instead of acting on stale data.
	public SavedPlan approve(UUID userId, UUID planId, long expectedVersion) {
		StoredMealPlan stored = find(userId, planId);
		if (stored.getStatus() == MealPlanStatus.APPROVED) {
			throw ApiException.conflict("This meal plan is already approved.");
		}
		if (!Objects.equals(stored.getVersion(), expectedVersion)) {
			throw ApiException.conflict("This meal plan was changed by someone else. Reload to see the latest version.");
		}
		SavedPlan saved = decode(stored);
		requireValid(saved.request(), saved.plan(), "This plan no longer meets its constraints and cannot be approved.");
		stored.approve(userId);
		plans.saveAndFlush(stored);
		publish(userId, stored, Action.PLAN_APPROVED, "Approved " + describe(saved.request()));
		return decode(stored);
	}

	// Only drafts can be discarded: an approved plan may already back a shopping list.
	public void discard(UUID userId, UUID planId) {
		StoredMealPlan stored = find(userId, planId);
		if (stored.getStatus() != MealPlanStatus.DRAFT) {
			throw ApiException.conflict("Approved meal plans cannot be discarded.");
		}
		plans.delete(stored);
		plans.flush();
		publish(userId, stored, Action.PLAN_DISCARDED, "Discarded a draft meal plan");
	}

	// For shopping-list reconciliation (MMF 4): the plan, only if it is APPROVED and in the
	// caller's household. A draft is a 409 so the UI can say "approve it first".
	@Transactional(readOnly = true)
	public MealPlan requireApproved(UUID userId, UUID planId) {
		StoredMealPlan stored = find(userId, planId);
		if (stored.getStatus() != MealPlanStatus.APPROVED) {
			throw ApiException.conflict("Approve this meal plan before using it for a shopping list.");
		}
		return decode(stored).plan();
	}

	private StoredMealPlan find(UUID userId, UUID planId) {
		return plans.findByIdAndHouseholdId(planId, households.requireHouseholdId(userId))
			.orElseThrow(() -> ApiException.notFound("That meal plan is not in your household."));
	}

	private void requireValid(MealPlanRequest request, MealPlan plan, String message) {
		List<Violation> violations = validator.validate(request, plan);
		if (!violations.isEmpty()) {
			throw ApiException.conflict(message + " First problem: " + violations.getFirst());
		}
	}

	// "a 5-day meal plan for 2 servings", for activity messages. It deliberately has no date:
	// the server only knows UTC, and the activity list already shows each event's local time.
	private static String describe(MealPlanRequest request) {
		return "a %d-day meal plan for %d %s".formatted(MealPlanRequest.DAYS, request.servings(),
			request.servings() == 1 ? "serving" : "servings");
	}

	private SavedPlan decode(StoredMealPlan stored) {
		return new SavedPlan(stored, json.readValue(stored.getRequestJson(), MealPlanRequest.class),
			json.readValue(stored.getPlanJson(), MealPlan.class));
	}

	private void publish(UUID userId, StoredMealPlan stored, Action action, String message) {
		events.publishEvent(new MealPlanChangedEvent(stored.getHouseholdId(), userId, stored.getId(), action, message));
	}

}
