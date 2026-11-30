package edu.gatech.cs3300.pantrypilot.household;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
public interface ResourceCommentRepository extends JpaRepository<ResourceComment, UUID> {
    List<ResourceComment> findByHouseholdIdAndResourceTypeAndResourceIdOrderByCreatedAtAsc(UUID householdId, String resourceType, UUID resourceId);
}