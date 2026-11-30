package edu.gatech.cs3300.pantrypilot.shopping;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

// One ingredient or extra item on a shopping list. quantity is an exact decimal for the
// whole line, in unit. conversionIssue is null when the unit is already settled.
@Entity
@Table(name = "shopping_lines")
public class ShoppingLine {

	@Id
	private UUID id;

	@Column(name = "list_id", nullable = false)
	private UUID listId;

	@Column(nullable = false, length = 100)
	private String name;

	@Column(nullable = false, precision = 18, scale = 6)
	private BigDecimal quantity;

	@Column(nullable = false, length = 30)
	private String unit;

	@Convert(converter = LineSourceConverter.class)
	@Column(nullable = false, length = 10)
	private LineSource source;

	@Column(name = "conversion_issue", length = 200)
	private String conversionIssue;

	@Column(nullable = false)
	private int position;

	protected ShoppingLine() {
	}

	public ShoppingLine(UUID listId, String name, BigDecimal quantity, String unit, LineSource source,
			String conversionIssue, int position) {
		this.id = UUID.randomUUID();
		this.listId = listId;
		this.name = name;
		this.quantity = quantity;
		this.unit = unit;
		this.source = source;
		this.conversionIssue = conversionIssue;
		this.position = position;
	}

	public UUID getId() {
		return id;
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

	public LineSource getSource() {
		return source;
	}

	public String getConversionIssue() {
		return conversionIssue;
	}

	public int getPosition() {
		return position;
	}

}
