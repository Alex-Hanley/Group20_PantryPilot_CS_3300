package edu.gatech.cs3300.pantrypilot.waste;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

// Every lookup takes a household id, so one household never sees another's discards.
public interface DiscardRepository extends JpaRepository<Discard, UUID> {

	List<Discard> findByHouseholdIdOrderByCreatedAtDesc(UUID householdId);

}
