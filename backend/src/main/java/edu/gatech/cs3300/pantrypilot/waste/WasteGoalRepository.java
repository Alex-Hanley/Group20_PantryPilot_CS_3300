package edu.gatech.cs3300.pantrypilot.waste;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

// Keyed by household id, so each household reads and writes only its own goal.
public interface WasteGoalRepository extends JpaRepository<WasteGoal, UUID> {
}
