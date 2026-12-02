package edu.gatech.cs3300.pantrypilot.household;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import edu.gatech.cs3300.pantrypilot.auth.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

@RestController
@RequestMapping("/api/households/current/members")
public class HouseholdMemberController {

	public record TransferRequest(@NotNull UUID memberId) { }

	private final HouseholdService households;

	public HouseholdMemberController(HouseholdService households) { this.households = households; }

	@DeleteMapping("/{memberId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void remove(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID memberId) {
		households.removeMember(user.id(), memberId);
	}

	@PostMapping("/transfer-ownership")
	HouseholdService.HouseholdSummary transfer(@AuthenticationPrincipal CurrentUser user,
			@Valid @RequestBody TransferRequest body) {
		return households.transferOwnership(user.id(), body.memberId());
	}
}