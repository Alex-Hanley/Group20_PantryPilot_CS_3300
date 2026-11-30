package edu.gatech.cs3300.pantrypilot.household;

import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "household_comments")
public class ResourceComment {
    @Id private UUID id;
    @Column(name = "household_id", nullable = false) private UUID householdId;
    @Column(name = "author_user_id", nullable = false) private UUID authorUserId;
    @Column(name = "resource_type", nullable = false, length = 20) private String resourceType;
    @Column(name = "resource_id", nullable = false) private UUID resourceId;
    @Column(nullable = false, length = 1000) private String body;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    protected ResourceComment() { }
    public ResourceComment(UUID householdId, UUID authorUserId, String resourceType, UUID resourceId, String body) {
        this.id = UUID.randomUUID(); this.householdId = householdId; this.authorUserId = authorUserId;
        this.resourceType = resourceType; this.resourceId = resourceId; this.body = body;
        this.createdAt = Instant.now(); this.updatedAt = this.createdAt;
    }
    public UUID getId() { return id; }
    public UUID getHouseholdId() { return householdId; }
    public UUID getAuthorUserId() { return authorUserId; }
    public String getResourceType() { return resourceType; }
    public UUID getResourceId() { return resourceId; }
    public String getBody() { return body; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void update(String body) { this.body = body; this.updatedAt = Instant.now(); }
}