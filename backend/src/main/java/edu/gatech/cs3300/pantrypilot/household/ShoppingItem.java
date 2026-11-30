package edu.gatech.cs3300.pantrypilot.household;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.*;

@Entity @Table(name = "shopping_items")
public class ShoppingItem {
    @Id private UUID id;
    @Column(name="household_id", nullable=false) private UUID householdId;
    @Column(nullable=false, length=200) private String name;
    @Column(nullable=false, precision=18, scale=6) private BigDecimal quantity;
    @Column(nullable=false, length=30) private String unit;
    @Column(name="assigned_user_id") private UUID assignedUserId;
    @Column(nullable=false) private boolean purchased;
    @Column(name="created_at", nullable=false) private Instant createdAt;
    @Column(name="updated_at", nullable=false) private Instant updatedAt;
    @Version @Column(nullable=false) private Long version;
    protected ShoppingItem() { }
    public ShoppingItem(UUID householdId, String name, BigDecimal quantity, String unit) { this.id=UUID.randomUUID(); this.householdId=householdId; this.name=name; this.quantity=quantity; this.unit=unit; this.createdAt=Instant.now(); this.updatedAt=this.createdAt; }
    public UUID getId(){return id;} public UUID getHouseholdId(){return householdId;} public String getName(){return name;} public BigDecimal getQuantity(){return quantity;} public String getUnit(){return unit;} public UUID getAssignedUserId(){return assignedUserId;} public boolean isPurchased(){return purchased;} public Instant getCreatedAt(){return createdAt;} public Instant getUpdatedAt(){return updatedAt;} public Long getVersion(){return version;}
    public void assign(UUID userId){assignedUserId=userId; updatedAt=Instant.now();} public void unassign(){assignedUserId=null; updatedAt=Instant.now();}
}