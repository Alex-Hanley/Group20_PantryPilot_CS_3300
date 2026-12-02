package edu.gatech.cs3300.pantrypilot.shopping;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

// One household's shopping list. Ingredient lines live in shopping_lines. submissionId
// stays empty until a purchase is applied, and then it identifies that apply.
@Entity
@Table(name = "shopping_lists")
public class ShoppingList {

	@Id
	private UUID id;

	@Column(name = "household_id", nullable = false)
	private UUID householdId;

	@Column(name = "submission_id", length = 80)
	private String submissionId;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected ShoppingList() {
	}

	public ShoppingList(UUID householdId) {
		this.id = UUID.randomUUID();
		this.householdId = householdId;
		this.createdAt = Instant.now();
		this.updatedAt = this.createdAt;
	}

	public void recordSubmission(String submissionId) {
		this.submissionId = submissionId;
		this.updatedAt = Instant.now();
	}

	public UUID getId() {
		return id;
	}

	public UUID getHouseholdId() {
		return householdId;
	}

	public String getSubmissionId() {
		return submissionId;
	}

}
