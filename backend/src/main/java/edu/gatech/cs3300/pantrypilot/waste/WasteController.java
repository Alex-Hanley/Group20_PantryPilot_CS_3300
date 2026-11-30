package edu.gatech.cs3300.pantrypilot.waste;

import java.math.BigDecimal;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import edu.gatech.cs3300.pantrypilot.auth.CurrentUser;
import edu.gatech.cs3300.pantrypilot.common.Dates;
import edu.gatech.cs3300.pantrypilot.inventory.DiscardReason;

// REST API for waste analytics (MMF 5). All routes act on the caller's household.
@RestController
@RequestMapping("/api/waste")
public class WasteController {

	// monthlyLimit is in dollars; it is rounded to the cent.
	public record GoalRequest(BigDecimal monthlyLimit) {
	}

	private final WasteService waste;

	public WasteController(WasteService waste) {
		this.waste = waste;
	}

	// Totals and breakdowns of the household's discards, filtered by an inclusive date range
	// (YYYY-MM-DD), a category label, and a reason code. zone is the viewer's IANA time zone
	// (for example America/New_York), which decides which calendar day each discard falls on.
	@GetMapping("/summary")
	WasteSummary.Result summary(@AuthenticationPrincipal CurrentUser user,
			@RequestParam(required = false) String from, @RequestParam(required = false) String to,
			@RequestParam(required = false) String category, @RequestParam(required = false) String reason,
			@RequestParam(required = false) String zone) {
		WasteSummary.Filter filter = new WasteSummary.Filter(
			Dates.optional(from, "Enter a valid From date (YYYY-MM-DD), or leave it blank."),
			Dates.optional(to, "Enter a valid To date (YYYY-MM-DD), or leave it blank."),
			category == null || category.isBlank() ? null : category,
			reason == null || reason.isBlank() ? null : DiscardReason.fromCode(reason));
		return waste.summary(user.id(), filter, Dates.zone(zone));
	}

	// The monthly goal and this month's progress in the viewer's time zone (both null if none).
	@GetMapping("/goal")
	WasteService.GoalView goal(@AuthenticationPrincipal CurrentUser user, @RequestParam(required = false) String zone) {
		return waste.goal(user.id(), Dates.zone(zone));
	}

	@PutMapping("/goal")
	WasteService.GoalView setGoal(@AuthenticationPrincipal CurrentUser user, @RequestParam(required = false) String zone,
			@RequestBody GoalRequest body) {
		return waste.setGoal(user.id(), body.monthlyLimit(), Dates.zone(zone));
	}

	@DeleteMapping("/goal")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void removeGoal(@AuthenticationPrincipal CurrentUser user) {
		waste.removeGoal(user.id());
	}

}
