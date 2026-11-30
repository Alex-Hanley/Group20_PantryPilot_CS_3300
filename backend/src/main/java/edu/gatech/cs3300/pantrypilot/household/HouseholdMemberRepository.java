package edu.gatech.cs3300.pantrypilot.household;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface HouseholdMemberRepository extends JpaRepository<HouseholdMember, UUID> {

	Optional<HouseholdMember> findByUserId(UUID userId);

	Optional<HouseholdMember> findByHouseholdIdAndUserId(UUID householdId, UUID userId);

	List<HouseholdMember> findByHouseholdId(UUID householdId);

	List<HouseholdMember> findByHouseholdIdOrderByJoinedAtAsc(UUID householdId);

}
