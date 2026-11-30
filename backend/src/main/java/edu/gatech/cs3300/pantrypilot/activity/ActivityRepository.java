package edu.gatech.cs3300.pantrypilot.activity;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityRepository extends JpaRepository<ActivityEvent, UUID> {

	List<ActivityEvent> findByHouseholdIdOrderByCreatedAtDesc(UUID householdId, Limit limit);

}
