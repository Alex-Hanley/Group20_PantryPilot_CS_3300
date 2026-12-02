package edu.gatech.cs3300.pantrypilot.household;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
public interface ShoppingItemRepository extends JpaRepository<ShoppingItem, UUID> {
 List<ShoppingItem> findByHouseholdIdOrderByCreatedAtAsc(UUID householdId);
 Optional<ShoppingItem> findByIdAndHouseholdId(UUID id, UUID householdId);
 List<ShoppingItem> findByHouseholdIdAndAssignedUserId(UUID householdId, UUID userId);
}