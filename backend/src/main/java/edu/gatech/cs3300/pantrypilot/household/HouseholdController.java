package edu.gatech.cs3300.pantrypilot.household;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import edu.gatech.cs3300.pantrypilot.auth.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/households")
public class HouseholdController {

	public record CreateHouseholdRequest(@NotBlank @Size(max = 60) String name) {
	}

	private final HouseholdService households;

	public HouseholdController(HouseholdService households) {
		this.households = households;
	}

	// Creates a household with the caller as its owner.
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	HouseholdService.HouseholdSummary create(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody CreateHouseholdRequest body) {
		return households.create(user.id(), body.name());
	}

	// The caller's household and its members.
	@GetMapping("/current")
	HouseholdService.HouseholdDetails current(@AuthenticationPrincipal CurrentUser user) {
		return households.detailsFor(user.id());
	}

}
