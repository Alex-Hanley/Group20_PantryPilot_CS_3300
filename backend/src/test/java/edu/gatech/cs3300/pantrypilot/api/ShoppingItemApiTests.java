package edu.gatech.cs3300.pantrypilot.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class ShoppingItemApiTests extends ApiTestSupport {
    @Test
    void householdMemberCanCreateAndAssignAShoppingItem() throws Exception {
        MockHttpSession owner = userWithHousehold("Owner");
        String code = read(mvc.perform(json(post("/api/households/current/invites"), "{}").session(owner)).andExpect(status().isCreated()), "$.code");
        MockHttpSession member = register(uniqueEmail(), "correct horse battery", "Member");
        mvc.perform(json(post("/api/households/join"), "{\"code\":\"%s\"}".formatted(code)).session(member)).andExpect(status().isOk());
        String memberId = read(mvc.perform(get("/api/auth/me").session(member)), "$.id");
        String itemId = read(mvc.perform(json(post("/api/shopping-items"), "{\"name\":\"Oats\",\"quantity\":2,\"unit\":\"bags\"}").session(owner)).andExpect(status().isCreated()), "$.id");
        mvc.perform(json(put("/api/shopping-items/{id}/assignment", itemId), "{\"userId\":\"%s\"}".formatted(memberId)).session(owner))
            .andExpect(status().isOk()).andExpect(jsonPath("$.assignedName").value("Member"));
        mvc.perform(get("/api/shopping-items").session(member)).andExpect(jsonPath("$[0].assignedUserId").value(memberId));
    }

    @Test
    void assignmentsRejectNonMembersAndHouseholdsCannotSeeEachOthersItems() throws Exception {
        MockHttpSession alice = userWithHousehold("Alice");
        MockHttpSession bob = userWithHousehold("Bob");
        String bobId = read(mvc.perform(get("/api/auth/me").session(bob)), "$.id");
        String itemId = read(mvc.perform(json(post("/api/shopping-items"), "{\"name\":\"Milk\",\"quantity\":1,\"unit\":\"carton\"}").session(alice)).andExpect(status().isCreated()), "$.id");
        mvc.perform(json(put("/api/shopping-items/{id}/assignment", itemId), "{\"userId\":\"%s\"}".formatted(bobId)).session(alice))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/api/shopping-items").session(bob)).andExpect(jsonPath("$[0]").doesNotExist());
    }

    @Test
    void removingAMemberClearsTheirShoppingAssignments() throws Exception {
        MockHttpSession owner = userWithHousehold("Owner");
        String code = read(mvc.perform(json(post("/api/households/current/invites"), "{}").session(owner)).andExpect(status().isCreated()), "$.code");
        MockHttpSession member = register(uniqueEmail(), "correct horse battery", "Member");
        mvc.perform(json(post("/api/households/join"), "{\"code\":\"%s\"}".formatted(code)).session(member)).andExpect(status().isOk());
        String memberId = read(mvc.perform(get("/api/auth/me").session(member)), "$.id");
        String itemId = read(mvc.perform(json(post("/api/shopping-items"), "{\"name\":\"Rice\",\"quantity\":1,\"unit\":\"bag\"}").session(owner)).andExpect(status().isCreated()), "$.id");
        mvc.perform(json(put("/api/shopping-items/{id}/assignment", itemId), "{\"userId\":\"%s\"}".formatted(memberId)).session(owner)).andExpect(status().isOk());
        mvc.perform(withCsrf(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/households/current/members/{id}", memberId)).session(owner)).andExpect(status().isNoContent());
        mvc.perform(get("/api/shopping-items").session(owner)).andExpect(jsonPath("$[0].assignedUserId").doesNotExist());
    }
}