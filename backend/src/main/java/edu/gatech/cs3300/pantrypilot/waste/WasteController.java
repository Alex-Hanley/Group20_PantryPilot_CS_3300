package edu.gatech.cs3300.pantrypilot.waste;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import edu.gatech.cs3300.pantrypilot.auth.CurrentUser;
import edu.gatech.cs3300.pantrypilot.common.Dates;
import edu.gatech.cs3300.pantrypilot.inventory.DiscardReason;

// REST API for waste analytics (MMF 5). All routes act on the caller's household.
@RestController
@RequestMapping("/api/waste")
public class WasteController {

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

}
