package edu.gatech.cs3300.pantrypilot.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

/**
 * Cross-feature regression tests for Austin's household functionality. These are deliberately
 * black-box requests through Spring Security and Flyway/Testcontainers, rather than repository
 * tests, so a missing household predicate or permission check is caught at the API boundary.
 */
class HouseholdIsolationIntegrationTests extends ApiTestSupport {

    @Test
    void householdIdsNeverAuthorizeAccessToAnotherHouseholdsResources() throws Exception {
        MockHttpSession alice = userWithHousehold("Alice");
        MockHttpSession bob = userWithHousehold("Bob");
        UUID resourceId = UUID.randomUUID();
        String commentId = read(mvc.perform(json(post("/api/comments"),
            "{\"resourceType\":\"MEAL_PLAN\",\"resourceId\":\"%s\",\"body\":\"private\"}".formatted(resourceId)).session(alice))
            .andExpect(status().isCreated()), "$.id");
        String itemId = read(mvc.perform(json(post("/api/shopping-items"),
            "{\"name\":\"Alice's item\",\"quantity\":1,\"unit\":\"each\"}").session(alice))
            .andExpect(status().isCreated()), "$.id");

        mvc.perform(get("/api/comments").param("resourceType", "MEAL_PLAN")
            .param("resourceId", resourceId.toString()).session(bob))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0]").doesNotExist());
        mvc.perform(withCsrf(delete("/api/comments/{id}", commentId)).session(bob))
            .andExpect(status().isNotFound());
        mvc.perform(json(put("/api/shopping-items/{id}/assignment", itemId), "{\"userId\":null}").session(bob))
            .andExpect(status().isNotFound());
        mvc.perform(get("/api/shopping-items").session(bob))
            .andExpect(jsonPath("$[0]").doesNotExist());
    }

    @Test
    void ownerControlsAreRejectedForMembersAndTheOldOwnerAfterTransfer() throws Exception {
        MockHttpSession owner = userWithHousehold("Owner");
        MockHttpSession guest = register(uniqueEmail(), "correct horse battery", "Guest");
        String ownerId = read(mvc.perform(get("/api/auth/me").session(owner)), "$.id");
        String guestId = read(mvc.perform(get("/api/auth/me").session(guest)), "$.id");
        String inviteCode = read(mvc.perform(json(post("/api/households/current/invites"), "{}").session(owner))
            .andExpect(status().isCreated()), "$.code");
        mvc.perform(json(post("/api/households/join"), "{\"code\":\"%s\"}".formatted(inviteCode)).session(guest))
            .andExpect(status().isOk());

        mvc.perform(json(post("/api/households/current/invites"), "{}").session(guest))
            .andExpect(status().isForbidden());
        mvc.perform(json(post("/api/households/current/members/transfer-ownership"),
            "{\"memberId\":\"%s\"}".formatted(ownerId)).session(guest))
            .andExpect(status().isForbidden());

        mvc.perform(json(post("/api/households/current/members/transfer-ownership"),
            "{\"memberId\":\"%s\"}".formatted(guestId)).session(owner))
            .andExpect(status().isOk());
        mvc.perform(json(post("/api/households/current/invites"), "{}").session(owner))
            .andExpect(status().isForbidden());
        mvc.perform(withCsrf(delete("/api/households/current/members/{id}", guestId)).session(owner))
            .andExpect(status().isForbidden());
    }

    @Test
    void aStaleInventoryEditCannotOverwriteAConcurrentChange() throws Exception {
        MockHttpSession first = userWithHousehold("First");
        String itemId = read(mvc.perform(json(post("/api/items"),
            "{\"name\":\"Rice\",\"quantity\":2,\"unit\":\"kg\",\"location\":\"Pantry\"}").session(first))
            .andExpect(status().isCreated()), "$.id");

        mvc.perform(json(post("/api/items/{id}/consume", itemId), "{\"amount\":1}").session(first))
            .andExpect(status().isOk()).andExpect(jsonPath("$.quantity").value(1));
        mvc.perform(json(put("/api/items/{id}", itemId),
            "{\"item\":{\"name\":\"Overwritten\",\"quantity\":9,\"unit\":\"kg\",\"location\":\"Pantry\"},\"version\":0}"
                ).session(first))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("Rice was changed by someone else. Reload to see the latest version."));
        mvc.perform(get("/api/items").session(first))
            .andExpect(jsonPath("$[0].name").value("Rice"))
            .andExpect(jsonPath("$[0].quantity").value(1));
    }

    @Test
    void inviteMetadataNeverReturnsTheRawCodeAndRevocationIsHouseholdScoped() throws Exception {
        MockHttpSession alice = userWithHousehold("Alice");
        MockHttpSession bob = userWithHousehold("Bob");
        var created = mvc.perform(json(post("/api/households/current/invites"), "{}").session(alice))
            .andExpect(status().isCreated()).andReturn();
        String id = com.jayway.jsonpath.JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        String code = com.jayway.jsonpath.JsonPath.read(created.getResponse().getContentAsString(), "$.code");
        mvc.perform(get("/api/households/current/invites").session(alice))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].code").doesNotExist());
        mvc.perform(withCsrf(delete("/api/households/current/invites/{id}", id)).session(bob))
            .andExpect(status().isNotFound());
        assertThat(code).isNotBlank();
        mvc.perform(json(post("/api/households/join"), "{\"code\":\"%s\"}".formatted(code)).session(bob))
            .andExpect(status().isConflict());
    }
}