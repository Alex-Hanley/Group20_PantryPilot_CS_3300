package edu.gatech.cs3300.pantrypilot.waste;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import edu.gatech.cs3300.pantrypilot.inventory.DiscardReason;
import edu.gatech.cs3300.pantrypilot.inventory.ItemDiscardedEvent;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

// One discarded amount of food. Rows are only ever inserted, never changed, so waste
// analytics always add up the same facts.
@Entity
@Table(name = "discard_events")
public class Discard {

	@Id
	private UUID id;

	@Column(name = "household_id", nullable = false)
	private UUID householdId;

	@Column(name = "actor_user_id")
	private UUID actorUserId;

	@Column(name = "item_id", nullable = false)
	private UUID itemId;

	@Column(name = "item_name", nullable = false, length = 100)
	private String itemName;

	@Column(nullable = false, precision = 18, scale = 6)
	private BigDecimal quantity;

	@Column(nullable = false, length = 30)
	private String unit;

	@Column(nullable = false, length = 50)
	private String category;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private DiscardReason reason;

	// Estimated value in dollars, or null when it was not recorded.
	@Column(precision = 10, scale = 2)
	private BigDecimal cost;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected Discard() {
	}

	Discard(ItemDiscardedEvent event, Instant createdAt) {
		this.id = UUID.randomUUID();
		this.householdId = event.householdId();
		this.actorUserId = event.actorUserId();
		this.itemId = event.itemId();
		this.itemName = event.itemName();
		this.quantity = event.amount();
		this.unit = event.unit();
		this.category = event.category();
		this.reason = event.reason();
		this.cost = event.cost();
		this.createdAt = createdAt;
	}

	public UUID getId() {
		return id;
	}

	public UUID getHouseholdId() {
		return householdId;
	}

	public UUID getItemId() {
		return itemId;
	}

	public String getItemName() {
		return itemName;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

	public String getUnit() {
		return unit;
	}

	public String getCategory() {
		return category;
	}

	public DiscardReason getReason() {
		return reason;
	}

	public BigDecimal getCost() {
		return cost;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
