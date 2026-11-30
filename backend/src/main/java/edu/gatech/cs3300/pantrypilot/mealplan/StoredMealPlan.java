package edu.gatech.cs3300.pantrypilot.mealplan;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

// A saved meal plan (table meal_plans). The request and plan are kept as JSON text and
// converted to and from the records by MealPlanService.
@Entity
@Table(name = "meal_plans")
public class StoredMealPlan {

	@Id
	private UUID id;

	@Column(name = "household_id", nullable = false)
	private UUID householdId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private MealPlanStatus status;

	@Column(name = "request_json", nullable = false)
	private String requestJson;

	@Column(name = "plan_json", nullable = false)
	private String planJson;

	@Column(name = "created_by")
	private UUID createdBy;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "approved_by")
	private UUID approvedBy;

	@Column(name = "approved_at")
	private Instant approvedAt;

	// Optimistic locking, as for inventory items: two members approving or discarding the
	// same draft at once cannot both succeed.
	@Version
	private Long version;

	protected StoredMealPlan() {
	}

	public StoredMealPlan(UUID householdId, UUID createdBy, String requestJson, String planJson) {
		this.id = UUID.randomUUID();
		this.householdId = householdId;
		this.status = MealPlanStatus.DRAFT;
		this.createdBy = createdBy;
		this.createdAt = Instant.now();
		this.requestJson = requestJson;
		this.planJson = planJson;
	}

	public void approve(UUID userId) {
		this.status = MealPlanStatus.APPROVED;
		this.approvedBy = userId;
		this.approvedAt = Instant.now();
	}

	public UUID getId() {
		return id;
	}

	public UUID getHouseholdId() {
		return householdId;
	}

	public MealPlanStatus getStatus() {
		return status;
	}

	public String getRequestJson() {
		return requestJson;
	}

	public String getPlanJson() {
		return planJson;
	}

	public UUID getCreatedBy() {
		return createdBy;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public UUID getApprovedBy() {
		return approvedBy;
	}

	public Instant getApprovedAt() {
		return approvedAt;
	}

	public Long getVersion() {
		return version;
	}

}
