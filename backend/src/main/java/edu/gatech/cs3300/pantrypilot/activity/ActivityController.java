package edu.gatech.cs3300.pantrypilot.activity;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import edu.gatech.cs3300.pantrypilot.auth.CurrentUser;
import edu.gatech.cs3300.pantrypilot.household.HouseholdService;

// The household's activity history, newest first.
@RestController
@RequestMapping("/api/activity")
public class ActivityController {

	// actorName is null if the person's account was deleted.
	public record ActivityResponse(UUID id, String action, String message, String actorName, UUID itemId, Instant time) {
	}

	static final int MAX_LIMIT = 200;

	private final ActivityRepository activity;
	private final HouseholdService households;

	public ActivityController(ActivityRepository activity, HouseholdService households) {
		this.activity = activity;
		this.households = households;
	}

	@GetMapping
	@Transactional(readOnly = true)
	List<ActivityResponse> list(@AuthenticationPrincipal CurrentUser user, @RequestParam(defaultValue = "50") int limit) {
		UUID householdId = households.requireHouseholdId(user.id());
		List<ActivityEvent> events = activity.findByHouseholdIdOrderByCreatedAtDesc(householdId,
			Limit.of(Math.clamp(limit, 1, MAX_LIMIT)));
		Map<UUID, String> names = households.displayNames(
			events.stream().map(ActivityEvent::getActorUserId).filter(Objects::nonNull).distinct().toList());
		return events.stream().map(e -> new ActivityResponse(e.getId(), e.getAction(), e.getMessage(),
			names.get(e.getActorUserId()), e.getItemId(), e.getCreatedAt())).toList();
	}

}
