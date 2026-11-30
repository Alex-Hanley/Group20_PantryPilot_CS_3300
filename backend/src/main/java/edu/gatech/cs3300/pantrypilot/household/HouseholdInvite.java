package edu.gatech.cs3300.pantrypilot.household;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "household_invites")
public class HouseholdInvite {

	@Id
	private UUID id;

	@Column(name = "household_id", nullable = false)
	private UUID householdId;

	@Column(name = "created_by", nullable = false)
	private UUID createdBy;

	@Column(name = "code_hash", nullable = false, unique = true, length = 64)
	private String codeHash;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	protected HouseholdInvite() {
	}

	public HouseholdInvite(UUID householdId, UUID createdBy, String codeHash, Instant expiresAt) {
		this.id = UUID.randomUUID();
		this.householdId = householdId;
		this.createdBy = createdBy;
		this.codeHash = codeHash;
		this.createdAt = Instant.now();
		this.expiresAt = expiresAt;
	}

	public UUID getId() {
		return id;
	}

	public UUID getHouseholdId() {
		return householdId;
	}

	public UUID getCreatedBy() {
		return createdBy;
	}

	public String getCodeHash() {
		return codeHash;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public Instant getRevokedAt() {
		return revokedAt;
	}

	public void revoke(Instant at) {
		this.revokedAt = at;
	}

	public boolean isUsableAt(Instant now) {
		return revokedAt == null && expiresAt.isAfter(now);
	}
}