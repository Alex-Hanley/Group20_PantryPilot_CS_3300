package edu.gatech.cs3300.pantrypilot.household;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import edu.gatech.cs3300.pantrypilot.auth.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@RestController
@RequestMapping("/api/households/current/invites")
public class HouseholdInviteController {

	public record CreateInviteRequest(@Min(1) @Max(HouseholdInviteService.MAX_EXPIRY_HOURS) Integer expiresInHours) {
	}

	public record InviteResponse(UUID id, String code, Instant createdAt, Instant expiresAt) {
	}

	public record InviteSummaryResponse(UUID id, Instant createdAt, Instant expiresAt) {
	}

	private final HouseholdInviteService invites;

	public HouseholdInviteController(HouseholdInviteService invites) {
		this.invites = invites;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	InviteResponse create(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody(required = false) CreateInviteRequest body) {
		var created = invites.create(user.id(), body == null ? null : body.expiresInHours());
		return new InviteResponse(created.id(), created.code(), created.createdAt(), created.expiresAt());
	}

	@GetMapping
	List<InviteSummaryResponse> list(@AuthenticationPrincipal CurrentUser user) {
		return invites.list(user.id()).stream()
			.map(invite -> new InviteSummaryResponse(invite.id(), invite.createdAt(), invite.expiresAt())).toList();
	}

	@DeleteMapping("/{inviteId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void revoke(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID inviteId) {
		invites.revoke(user.id(), inviteId);
	}
}