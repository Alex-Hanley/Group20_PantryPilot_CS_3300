package edu.gatech.cs3300.pantrypilot.inventory;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

// A pantry item. Quantities are exact decimals (up to 6 decimal places), so repeated
// consume and restore never drift the way binary floating point does.
@Entity
@Table(name = "items")
public class Item {

	@Id
	private UUID id;

	@Column(name = "household_id", nullable = false)
	private UUID householdId;

	@Column(nullable = false, length = 100)
	private String name;

	@Column(nullable = false, precision = 18, scale = 6)
	private BigDecimal quantity;

	@Column(nullable = false, length = 30)
	private String unit;

	@Column(nullable = false, length = 50)
	private String category;

	@Column(nullable = false, length = 50)
	private String location;

	// Optimistic locking: Hibernate adds "where version = ?" to every update and raises an
	// error if someone else saved first. Null until first saved, which is also how
	// Spring Data tells a new item from an existing one.
	@Version
	private Long version;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Item() {
	}

	public Item(UUID householdId, String name, BigDecimal quantity, String unit, String category, String location) {
		this.id = UUID.randomUUID();
		this.householdId = householdId;
		this.createdAt = Instant.now();
		update(name, quantity, unit, category, location);
	}

	public void update(String name, BigDecimal quantity, String unit, String category, String location) {
		this.name = name;
		this.quantity = quantity;
		this.unit = unit;
		this.category = category;
		this.location = location;
		this.updatedAt = Instant.now();
	}

	public void setQuantity(BigDecimal quantity) {
		this.quantity = quantity;
		this.updatedAt = Instant.now();
	}

	public UUID getId() {
		return id;
	}

	public UUID getHouseholdId() {
		return householdId;
	}

	public String getName() {
		return name;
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

	public String getLocation() {
		return location;
	}

	public Long getVersion() {
		return version;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}
