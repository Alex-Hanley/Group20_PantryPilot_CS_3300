package edu.gatech.cs3300.pantrypilot.waste;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.gatech.cs3300.pantrypilot.common.ApiException;
import edu.gatech.cs3300.pantrypilot.household.HouseholdService;

// Waste analytics for the caller's own household. The household always comes from the
// caller's membership, never from the request, so one household never sees another's waste.
@Service
@Transactional(readOnly = true)
public class WasteService {

	// monthlyLimit is null and progress is null when the household has no goal.
	public record GoalView(BigDecimal monthlyLimit, WasteSummary.GoalProgress progress) {

		static final GoalView NONE = new GoalView(null, null);
	}

	static final BigDecimal MAX_LIMIT = new BigDecimal("99999999.99");

	private final DiscardRepository discards;
	private final WasteGoalRepository goals;
	private final HouseholdService households;
	private final ApplicationEventPublisher events;

	public WasteService(DiscardRepository discards, WasteGoalRepository goals, HouseholdService households,
			ApplicationEventPublisher events) {
		this.discards = discards;
		this.goals = goals;
		this.households = households;
		this.events = events;
	}

	public WasteSummary.Result summary(UUID userId, WasteSummary.Filter filter, ZoneId zone) {
		return WasteSummary.summarize(discardsFor(userId), filter, zone);
	}

	// The goal and this month's progress, where "this month" is the month of today's date in
	// the viewer's time zone.
	public GoalView goal(UUID userId, ZoneId zone) {
		UUID householdId = households.requireHouseholdId(userId);
		return goals.findById(householdId)
			.map(goal -> view(goal.getMonthlyLimit(), householdId, zone))
			.orElse(GoalView.NONE);
	}

	@Transactional
	public GoalView setGoal(UUID userId, BigDecimal monthlyLimit, ZoneId zone) {
		BigDecimal limit = checkLimit(monthlyLimit);
		UUID householdId = households.requireHouseholdId(userId);
		WasteGoal goal = goals.findById(householdId).orElseGet(() -> new WasteGoal(householdId, limit));
		goal.setMonthlyLimit(limit);
		goals.saveAndFlush(goal);
		events.publishEvent(new WasteGoalChangedEvent(householdId, userId, "Set the monthly waste goal to " + dollars(limit)));
		return view(limit, householdId, zone);
	}

	@Transactional
	public void removeGoal(UUID userId) {
		UUID householdId = households.requireHouseholdId(userId);
		goals.findById(householdId).ifPresent(goal -> {
			goals.delete(goal);
			goals.flush();
			events.publishEvent(new WasteGoalChangedEvent(householdId, userId, "Removed the monthly waste goal"));
		});
	}

	// A dollar amount of zero or more, to the cent. Zero means a zero-waste month.
	// The message matches checkGoal in src/waste.ts.
	static BigDecimal checkLimit(BigDecimal monthlyLimit) {
		if (monthlyLimit == null || monthlyLimit.signum() < 0) {
			throw ApiException.badRequest("Enter a monthly limit of zero dollars or more.");
		}
		BigDecimal cents = monthlyLimit.setScale(2, RoundingMode.HALF_UP);
		if (cents.compareTo(MAX_LIMIT) > 0) {
			throw ApiException.badRequest("That monthly limit is too large.");
		}
		return cents;
	}

	static String dollars(BigDecimal amount) {
		return NumberFormat.getCurrencyInstance(Locale.US).format(amount);
	}

	private GoalView view(BigDecimal limit, UUID householdId, ZoneId zone) {
		List<Discard> all = discards.findByHouseholdIdOrderByCreatedAtDesc(householdId);
		return new GoalView(limit, WasteSummary.goalProgress(all, limit, LocalDate.now(zone), zone));
	}

	List<Discard> discardsFor(UUID userId) {
		return discards.findByHouseholdIdOrderByCreatedAtDesc(households.requireHouseholdId(userId));
	}

}
