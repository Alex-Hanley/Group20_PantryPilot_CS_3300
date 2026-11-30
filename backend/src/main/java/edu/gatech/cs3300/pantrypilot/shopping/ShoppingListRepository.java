package edu.gatech.cs3300.pantrypilot.shopping;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

// Every lookup takes a household id, so there is no way to load another household's list.
public interface ShoppingListRepository extends JpaRepository<ShoppingList, UUID> {

	Optional<ShoppingList> findByIdAndHouseholdId(UUID id, UUID householdId);

	List<ShoppingList> findByHouseholdIdOrderByCreatedAtDesc(UUID householdId);

}
