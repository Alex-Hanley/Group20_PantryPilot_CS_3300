package edu.gatech.cs3300.pantrypilot.mealplan;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

// Every lookup takes a household id, so there is no way to load another household's plan.
public interface MealPlanRepository extends JpaRepository<StoredMealPlan, UUID> {

	List<StoredMealPlan> findByHouseholdIdOrderByCreatedAtDesc(UUID householdId);

	List<StoredMealPlan> findByHouseholdIdAndStatusOrderByCreatedAtDesc(UUID householdId, MealPlanStatus status);

	Optional<StoredMealPlan> findByIdAndHouseholdId(UUID id, UUID householdId);

}
