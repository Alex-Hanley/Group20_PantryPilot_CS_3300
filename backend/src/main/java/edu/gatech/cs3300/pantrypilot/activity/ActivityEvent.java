package edu.gatech.cs3300.pantrypilot.activity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

// One line of household history. Entries are only ever inserted, never changed.
@Entity
@Table(name = "activity_events")
public class ActivityEvent {

	@Id
	private UUID id;

	@Column(name = "household_id", nullable = false)
	private UUID householdId;

	@Column(name = "actor_user_id")
	private UUID actorUserId;

	@Column(name = "item_id")
	private UUID itemId;

	@Column(nullable = false, length = 20)
	private String action;

	@Column(nullable = false, length = 300)
	private String message;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected ActivityEvent() {
	}

	public ActivityEvent(UUID householdId, UUID actorUserId, UUID itemId, String action, String message) {
		this.id = UUID.randomUUID();
		this.householdId = householdId;
		this.actorUserId = actorUserId;
		this.itemId = itemId;
		this.action = action;
		this.message = message.length() > 300 ? message.substring(0, 300) : message;
		this.createdAt = Instant.now();
	}

	public UUID getId() {
		return id;
	}

	public UUID getActorUserId() {
		return actorUserId;
	}

	public UUID getItemId() {
		return itemId;
	}

	public String getAction() {
		return action;
	}

	public String getMessage() {
		return message;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
