package edu.gatech.cs3300.pantrypilot.household;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.gatech.cs3300.pantrypilot.auth.AppUser;
import edu.gatech.cs3300.pantrypilot.auth.UserRepository;
import edu.gatech.cs3300.pantrypilot.common.ApiException;

// Households and membership. requireHouseholdId is the single place every household-scoped
// feature asks "which household does this user act on?" The answer always comes from the
// membership table, never from the request, so one household cannot reach another's data.
@Service
public class HouseholdService {

	public record HouseholdSummary(UUID id, String name, HouseholdRole role) {
	}

	public record Member(UUID userId, String displayName, HouseholdRole role) {
	}

	public record HouseholdDetails(UUID id, String name, HouseholdRole role, List<Member> members) {
	}

	private final HouseholdRepository households;
	private final HouseholdMemberRepository members;
	private final UserRepository users;

	public HouseholdService(HouseholdRepository households, HouseholdMemberRepository members, UserRepository users) {
		this.households = households;
		this.members = members;
		this.users = users;
	}

	@Transactional
	public HouseholdSummary create(UUID userId, String name) {
		if (members.findByUserId(userId).isPresent()) {
			throw ApiException.conflict("You already belong to a household.");
		}
		Household household = households.save(new Household(name.trim()));
		members.save(new HouseholdMember(household.getId(), userId, HouseholdRole.OWNER));
		return new HouseholdSummary(household.getId(), household.getName(), HouseholdRole.OWNER);
	}

	@Transactional(readOnly = true)
	public Optional<HouseholdSummary> summaryFor(UUID userId) {
		return members.findByUserId(userId).map(member -> {
			Household household = households.findById(member.getHouseholdId()).orElseThrow();
			return new HouseholdSummary(household.getId(), household.getName(), member.getRole());
		});
	}

	@Transactional(readOnly = true)
	public HouseholdDetails detailsFor(UUID userId) {
		HouseholdSummary summary = summaryFor(userId).orElseThrow(HouseholdService::noHousehold);
		List<HouseholdMember> memberships = members.findByHouseholdIdOrderByJoinedAtAsc(summary.id());
		Map<UUID, String> names = displayNames(memberships.stream().map(HouseholdMember::getUserId).toList());
		return new HouseholdDetails(summary.id(), summary.name(), summary.role(), memberships.stream()
			.map(m -> new Member(m.getUserId(), names.get(m.getUserId()), m.getRole())).toList());
	}

	@Transactional(readOnly = true)
	public UUID requireHouseholdId(UUID userId) {
		return members.findByUserId(userId).map(HouseholdMember::getHouseholdId).orElseThrow(HouseholdService::noHousehold);
	}

	private static ApiException noHousehold() {
		return ApiException.forbidden("Create a household before using the pantry.");
	}

	// Display names by user id, for showing who did what.
	@Transactional(readOnly = true)
	public Map<UUID, String> displayNames(List<UUID> userIds) {
		return users.findAllById(userIds).stream().collect(Collectors.toMap(AppUser::getId, AppUser::getDisplayName, (a, b) -> a));
	}

}
