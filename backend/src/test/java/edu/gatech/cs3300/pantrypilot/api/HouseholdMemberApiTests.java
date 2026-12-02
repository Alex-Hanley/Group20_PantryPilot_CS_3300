package edu.gatech.cs3300.pantrypilot.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class HouseholdMemberApiTests extends ApiTestSupport {

	@Test
	void ownerCanTransferOwnershipToAnExistingMember() throws Exception {
		MockHttpSession owner = userWithHousehold("Owner");
		String ownerId = read(mvc.perform(get("/api/auth/me").session(owner)), "$.id");
		String code = read(mvc.perform(json(post("/api/households/current/invites"), "{}").session(owner))
			.andExpect(status().isCreated()), "$.code");
		MockHttpSession member = register(uniqueEmail(), "correct horse battery", "Member");
		mvc.perform(json(post("/api/households/join"), "{\"code\": \"%s\"}".formatted(code)).session(member))
			.andExpect(status().isOk());
		String memberId = read(mvc.perform(get("/api/auth/me").session(member)), "$.id");

		mvc.perform(json(post("/api/households/current/members/transfer-ownership"),
			"{\"memberId\": \"%s\"}".formatted(memberId)).session(owner))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.role").value("MEMBER"));
		mvc.perform(get("/api/auth/me").session(member)).andExpect(jsonPath("$.household.role").value("OWNER"));
		mvc.perform(get("/api/auth/me").session(owner)).andExpect(jsonPath("$.household.role").value("MEMBER"));
		// The old owner is no longer allowed to perform owner-only operations.
		mvc.perform(json(post("/api/households/current/invites"), "{}").session(owner)).andExpect(status().isForbidden());
		org.junit.jupiter.api.Assertions.assertNotEquals(ownerId, memberId);
	}

	@Test
	void ownerCanRemoveAnotherMemberButCannotRemoveThemself() throws Exception {
		MockHttpSession owner = userWithHousehold("Owner");
		String code = read(mvc.perform(json(post("/api/households/current/invites"), "{}").session(owner))
			.andExpect(status().isCreated()), "$.code");
		MockHttpSession member = register(uniqueEmail(), "correct horse battery", "Member");
		mvc.perform(json(post("/api/households/join"), "{\"code\": \"%s\"}".formatted(code)).session(member))
			.andExpect(status().isOk());
		String memberId = read(mvc.perform(get("/api/auth/me").session(member)), "$.id");
		String ownerId = read(mvc.perform(get("/api/auth/me").session(owner)), "$.id");

		mvc.perform(withCsrf(delete("/api/households/current/members/{id}", memberId)).session(owner))
			.andExpect(status().isNoContent());
		mvc.perform(get("/api/auth/me").session(member)).andExpect(jsonPath("$.household").doesNotExist());
		mvc.perform(withCsrf(delete("/api/households/current/members/{id}", ownerId)).session(owner))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("The owner cannot remove themself. Transfer ownership first."));
	}

	@Test
	void nonOwnersCannotManageMembersAndUnknownTargetsDoNotLeakData() throws Exception {
		MockHttpSession owner = userWithHousehold("Owner");
		MockHttpSession member = register(uniqueEmail(), "correct horse battery", "Member");
		String ownerId = read(mvc.perform(get("/api/auth/me").session(owner)), "$.id");
		mvc.perform(json(post("/api/households/current/members/transfer-ownership"),
			"{\"memberId\": \"%s\"}".formatted(ownerId)).session(member))
			.andExpect(status().isForbidden());
		mvc.perform(withCsrf(delete("/api/households/current/members/{id}", ownerId)).session(member))
			.andExpect(status().isForbidden());
		mvc.perform(withCsrf(delete("/api/households/current/members/{id}", java.util.UUID.randomUUID())).session(owner))
			.andExpect(status().isNotFound());
	}
}