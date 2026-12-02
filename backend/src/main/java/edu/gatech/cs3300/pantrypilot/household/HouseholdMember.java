package edu.gatech.cs3300.pantrypilot.household;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

// Links a user to their household with a role. Ids are stored directly (no JPA
// relationships) to keep queries explicit and household scoping easy to see.
@Entity
@Table(name = "household_members")
public class HouseholdMember {

	@Id
	private UUID id;

	@Column(name = "household_id", nullable = false)
	private UUID householdId;

	@Column(name = "user_id", nullable = false, unique = true)
	private UUID userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private HouseholdRole role;

	@Column(name = "joined_at", nullable = false)
	private Instant joinedAt;

	@Version
	private Long version;

	protected HouseholdMember() {
	}

	public HouseholdMember(UUID householdId, UUID userId, HouseholdRole role) {
		this.id = UUID.randomUUID();
		this.householdId = householdId;
		this.userId = userId;
		this.role = role;
		this.joinedAt = Instant.now();
	}

	public UUID getHouseholdId() {
		return householdId;
	}

	public UUID getUserId() {
		return userId;
	}

	public HouseholdRole getRole() {
		return role;
	}

	public UUID getId() {
		return id;
	}

	public Long getVersion() {
		return version;
	}

	public void setRole(HouseholdRole role) {
		this.role = role;
	}

}
