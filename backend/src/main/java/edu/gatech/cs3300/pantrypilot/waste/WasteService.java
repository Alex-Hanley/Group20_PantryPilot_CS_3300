package edu.gatech.cs3300.pantrypilot.waste;

import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.gatech.cs3300.pantrypilot.household.HouseholdService;

// Waste analytics for the caller's own household. The household always comes from the
// caller's membership, never from the request, so one household never sees another's waste.
@Service
@Transactional(readOnly = true)
public class WasteService {

	private final DiscardRepository discards;
	private final HouseholdService households;

	public WasteService(DiscardRepository discards, HouseholdService households) {
		this.discards = discards;
		this.households = households;
	}

	public WasteSummary.Result summary(UUID userId, WasteSummary.Filter filter, ZoneId zone) {
		return WasteSummary.summarize(discardsFor(userId), filter, zone);
	}

	List<Discard> discardsFor(UUID userId) {
		return discards.findByHouseholdIdOrderByCreatedAtDesc(households.requireHouseholdId(userId));
	}

}
