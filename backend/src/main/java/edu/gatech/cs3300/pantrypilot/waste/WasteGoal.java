package edu.gatech.cs3300.pantrypilot.waste;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

// A household's monthly limit, in dollars, on the estimated cost of discarded food.
// The household id is the key, so a household has at most one goal.
@Entity
@Table(name = "waste_goals")
public class WasteGoal {

	@Id
	@Column(name = "household_id")
	private UUID householdId;

	@Column(name = "monthly_limit", nullable = false, precision = 10, scale = 2)
	private BigDecimal monthlyLimit;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected WasteGoal() {
	}

	WasteGoal(UUID householdId, BigDecimal monthlyLimit) {
		this.householdId = householdId;
		setMonthlyLimit(monthlyLimit);
	}

	void setMonthlyLimit(BigDecimal monthlyLimit) {
		this.monthlyLimit = monthlyLimit;
		this.updatedAt = Instant.now();
	}

	public UUID getHouseholdId() {
		return householdId;
	}

	public BigDecimal getMonthlyLimit() {
		return monthlyLimit;
	}

}
