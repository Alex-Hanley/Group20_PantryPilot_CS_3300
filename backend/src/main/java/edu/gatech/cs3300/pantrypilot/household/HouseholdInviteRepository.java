package edu.gatech.cs3300.pantrypilot.household;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface HouseholdInviteRepository extends JpaRepository<HouseholdInvite, UUID> {

	Optional<HouseholdInvite> findByCodeHash(String codeHash);

	List<HouseholdInvite> findByHouseholdIdAndRevokedAtIsNullOrderByCreatedAtDesc(UUID householdId);
}