package edu.gatech.cs3300.pantrypilot.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class HouseholdInviteApiTests extends ApiTestSupport {

	@Test
	void anOwnerCanCreateListAndRevokeAnInviteWithoutPersistingTheRawCode() throws Exception {
		MockHttpSession owner = userWithHousehold("Owner");
		var created = mvc.perform(json(post("/api/households/current/invites"), "{\"expiresInHours\": 24}").session(owner))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").exists())
			.andExpect(jsonPath("$.code").isString())
			.andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.hasLength(24)))
			.andExpect(jsonPath("$.expiresAt").exists())
			.andReturn();
		String id = com.jayway.jsonpath.JsonPath.read(created.getResponse().getContentAsString(), "$.id");

		mvc.perform(get("/api/households/current/invites").session(owner))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].id").value(id))
			.andExpect(jsonPath("$[0].code").doesNotExist());

		mvc.perform(withCsrf(delete("/api/households/current/invites/{id}", id)).session(owner))
			.andExpect(status().isNoContent());
		mvc.perform(get("/api/households/current/invites").session(owner))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0]").doesNotExist());
	}

	@Test
	void membersCannotCreateOrListOrRevokeInvites() throws Exception {
		MockHttpSession owner = userWithHousehold("Owner");
		String inviteId = read(mvc.perform(json(post("/api/households/current/invites"), "{}").session(owner))
			.andExpect(status().isCreated()), "$.id");
		MockHttpSession member = register(uniqueEmail(), "correct horse battery", "Member");

		// The current membership schema permits one household per user; joining is added in task 2.
		mvc.perform(json(post("/api/households/current/invites"), "{}")
			.session(member)).andExpect(status().isForbidden());
		mvc.perform(get("/api/households/current/invites").session(member)).andExpect(status().isForbidden());
		mvc.perform(withCsrf(delete("/api/households/current/invites/{id}", inviteId)).session(member))
			.andExpect(status().isForbidden());
	}

	@Test
	void expirationIsValidatedAndCustomDurationsHaveBounds() throws Exception {
		MockHttpSession owner = userWithHousehold("Owner");
		mvc.perform(json(post("/api/households/current/invites"), "{\"expiresInHours\": 0}").session(owner))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.expiresInHours").exists());
		mvc.perform(json(post("/api/households/current/invites"), "{\"expiresInHours\": 169}").session(owner))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.expiresInHours").exists());
	}

	@Test
	void inviteRoutesRequireAuthentication() throws Exception {
		mvc.perform(get("/api/households/current/invites")).andExpect(status().isUnauthorized());
		mvc.perform(json(post("/api/households/current/invites"), "{}")).andExpect(status().isUnauthorized());
	}
}