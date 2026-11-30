package edu.gatech.cs3300.pantrypilot.household;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.gatech.cs3300.pantrypilot.common.ApiException;

@Service
public class HouseholdInviteService {

	public static final int DEFAULT_EXPIRY_HOURS = 72;
	public static final int MAX_EXPIRY_HOURS = 168;

	public record CreatedInvite(UUID id, String code, Instant createdAt, Instant expiresAt) {
	}

	public record InviteSummary(UUID id, Instant createdAt, Instant expiresAt) {
	}

	private final HouseholdInviteRepository invites;
	private final HouseholdMemberRepository members;
	private final HouseholdRepository households;
	private final SecureRandom random;

	public HouseholdInviteService(HouseholdInviteRepository invites, HouseholdMemberRepository members,
			HouseholdRepository households) {
		this.invites = invites;
		this.members = members;
		this.households = households;
		this.random = new SecureRandom();
	}

	@Transactional
	public CreatedInvite create(UUID userId, Integer requestedHours) {
		HouseholdMember owner = requireOwner(userId);
		int hours = requestedHours == null ? DEFAULT_EXPIRY_HOURS : requestedHours;
		if (hours < 1 || hours > MAX_EXPIRY_HOURS) {
			throw ApiException.badRequest("Invite expiration must be between 1 and 168 hours.");
		}

		String code = generateCode();
		HouseholdInvite invite = invites.save(new HouseholdInvite(owner.getHouseholdId(), userId, hash(code),
			Instant.now().plus(Duration.ofHours(hours))));
		return new CreatedInvite(invite.getId(), code, invite.getCreatedAt(), invite.getExpiresAt());
	}

	@Transactional(readOnly = true)
	public List<InviteSummary> list(UUID userId) {
		HouseholdMember owner = requireOwner(userId);
		Instant now = Instant.now();
		return invites.findByHouseholdIdAndRevokedAtIsNullOrderByCreatedAtDesc(owner.getHouseholdId()).stream()
			.filter(invite -> invite.isUsableAt(now))
			.map(invite -> new InviteSummary(invite.getId(), invite.getCreatedAt(), invite.getExpiresAt()))
			.toList();
	}

	@Transactional
	public void revoke(UUID userId, UUID inviteId) {
		HouseholdMember owner = requireOwner(userId);
		HouseholdInvite invite = invites.findById(inviteId)
			.filter(value -> value.getHouseholdId().equals(owner.getHouseholdId()))
			.orElseThrow(() -> ApiException.notFound("Invite not found."));
		if (invite.getRevokedAt() == null) {
			invite.revoke(Instant.now());
		}
	}

	@Transactional(readOnly = true)
	public HouseholdInvite findUsable(String code) {
		if (code == null || code.isBlank()) {
			throw ApiException.badRequest("Enter an invite code.");
		}
		return invites.findByCodeHash(hash(code.trim()))
			.filter(invite -> invite.isUsableAt(Instant.now()))
			.orElseThrow(() -> ApiException.notFound("This invite code is invalid, expired, or revoked."));
	}

	@Transactional
	public HouseholdService.HouseholdSummary redeem(UUID userId, String code) {
		if (members.findByUserId(userId).isPresent()) {
			throw ApiException.conflict("You already belong to a household. Leave your current household before joining another.");
		}
		HouseholdInvite invite = findUsable(code);
		Household household = households.findById(invite.getHouseholdId())
			.orElseThrow(() -> ApiException.notFound("The household for this invite no longer exists."));
		members.save(new HouseholdMember(invite.getHouseholdId(), userId, HouseholdRole.MEMBER));
		return new HouseholdService.HouseholdSummary(household.getId(), household.getName(), HouseholdRole.MEMBER);
	}

	private HouseholdMember requireOwner(UUID userId) {
		return members.findByUserId(userId)
			.filter(member -> member.getRole() == HouseholdRole.OWNER)
			.orElseThrow(() -> ApiException.forbidden("Only the household owner can manage invite codes."));
	}

	private String generateCode() {
		byte[] bytes = new byte[18];
		random.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	static String hash(String code) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8));
			StringBuilder result = new StringBuilder(64);
			for (byte value : digest) result.append(String.format("%02x", value));
			return result.toString();
		} catch (NoSuchAlgorithmException impossible) {
			throw new IllegalStateException("SHA-256 is required by the Java runtime.", impossible);
		}
	}
}