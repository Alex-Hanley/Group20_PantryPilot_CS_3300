package edu.gatech.cs3300.pantrypilot.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class HouseholdJoinApiTests extends ApiTestSupport {

	@Test
	void anUnaffiliatedUserCanRedeemAnInviteAndBecomesAMember() throws Exception {
		MockHttpSession owner = userWithHousehold("Owner");
		String code = read(mvc.perform(json(post("/api/households/current/invites"), "{}").session(owner))
			.andExpect(status().isCreated()), "$.code");
		MockHttpSession guest = register(uniqueEmail(), "correct horse battery", "Guest");

		mvc.perform(json(post("/api/households/join"), "{\"code\": \" %s \"}".formatted(code)).session(guest))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Owner's home"))
			.andExpect(jsonPath("$.role").value("MEMBER"));
		mvc.perform(get("/api/households/current").session(guest))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.members[1].displayName").value("Guest"));
	}

	@Test
	void usersAlreadyInAHouseholdCannotRedeemAnotherInvite() throws Exception {
		MockHttpSession owner = userWithHousehold("Owner");
		String code = read(mvc.perform(json(post("/api/households/current/invites"), "{}").session(owner))
			.andExpect(status().isCreated()), "$.code");
		MockHttpSession member = register(uniqueEmail(), "correct horse battery", "Member");
		mvc.perform(json(post("/api/households/join"), "{\"code\": \"%s\"}".formatted(code)).session(member))
			.andExpect(status().isOk());

		String secondCode = read(mvc.perform(json(post("/api/households/current/invites"), "{}").session(owner))
			.andExpect(status().isCreated()), "$.code");
		mvc.perform(json(post("/api/households/join"), "{\"code\": \"%s\"}".formatted(secondCode)).session(member))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("You already belong to a household. Leave your current household before joining another."));
	}

	@Test
	void invalidAndRevokedCodesCannotBeRedeemed() throws Exception {
		MockHttpSession owner = userWithHousehold("Owner");
		var created = mvc.perform(json(post("/api/households/current/invites"), "{}").session(owner))
			.andExpect(status().isCreated()).andReturn();
		String inviteId = com.jayway.jsonpath.JsonPath.read(created.getResponse().getContentAsString(), "$.id");
		String code = com.jayway.jsonpath.JsonPath.read(created.getResponse().getContentAsString(), "$.code");
		mvc.perform(withCsrf(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
			"/api/households/current/invites/{id}", inviteId)).session(owner)).andExpect(status().isNoContent());
		MockHttpSession guest = register(uniqueEmail(), "correct horse battery", "Guest");
		mvc.perform(json(post("/api/households/join"), "{\"code\": \"%s\"}".formatted(code)).session(guest))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("This invite code is invalid, expired, or revoked."));
		mvc.perform(json(post("/api/households/join"), "{\"code\": \"not-a-real-code\"}").session(guest))
			.andExpect(status().isNotFound());
	}

	@Test
	void joiningRequiresAuthenticationAndAValidBody() throws Exception {
		mvc.perform(json(post("/api/households/join"), "{\"code\": \"x\"}"))
			.andExpect(status().isUnauthorized());
		MockHttpSession guest = register(uniqueEmail(), "correct horse battery", "Guest");
		mvc.perform(json(post("/api/households/join"), "{\"code\": \" \"}").session(guest))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.code").exists());
	}
}