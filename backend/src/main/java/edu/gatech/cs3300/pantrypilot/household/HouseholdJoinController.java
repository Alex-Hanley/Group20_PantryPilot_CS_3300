package edu.gatech.cs3300.pantrypilot.household;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
public class HouseholdJoinController {

	public record JoinRequest(@NotBlank @Size(max = 64) String code) {
	}

	private final HouseholdInviteService invites;

	public HouseholdJoinController(HouseholdInviteService invites) {
		this.invites = invites;
	}

	@PostMapping("/join")
	@ResponseStatus(HttpStatus.OK)
	HouseholdService.HouseholdSummary join(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody JoinRequest body) {
		return invites.redeem(user.id(), body.code());
	}
}