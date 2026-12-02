package edu.gatech.cs3300.pantrypilot.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class ResourceCommentApiTests extends ApiTestSupport {
    @Test
    void householdMembersCanAddAndReadCommentsForSupportedResources() throws Exception {
        MockHttpSession session = userWithHousehold("Sam");
        UUID resourceId = UUID.randomUUID();
        String commentId = read(mvc.perform(json(post("/api/comments"),
            "{\"resourceType\":\"MEAL_PLAN\",\"resourceId\":\"%s\",\"body\":\"Use the spinach first\"}".formatted(resourceId)).session(session))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.authorName").value("Sam")), "$.id");
        mvc.perform(get("/api/comments").param("resourceType", "MEAL_PLAN").param("resourceId", resourceId.toString()).session(session))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].body").value("Use the spinach first"));
        mvc.perform(withCsrf(delete("/api/comments/{id}", commentId)).session(session)).andExpect(status().isNoContent());
    }

    @Test
    void commentsAreHouseholdScopedAndOnlyTheirAuthorCanDeleteThem() throws Exception {
        MockHttpSession alice = userWithHousehold("Alice");
        MockHttpSession bob = userWithHousehold("Bob");
        UUID resourceId = UUID.randomUUID();
        String id = read(mvc.perform(json(post("/api/comments"),
            "{\"resourceType\":\"SHOPPING_LIST\",\"resourceId\":\"%s\",\"body\":\"Buy oats\"}".formatted(resourceId)).session(alice))
            .andExpect(status().isCreated()), "$.id");
        mvc.perform(get("/api/comments").param("resourceType", "SHOPPING_LIST").param("resourceId", resourceId.toString()).session(bob))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0]").doesNotExist());
        mvc.perform(withCsrf(delete("/api/comments/{id}", id)).session(bob)).andExpect(status().isNotFound());
        mvc.perform(withCsrf(delete("/api/comments/{id}", id)).session(alice)).andExpect(status().isNoContent());
    }

    @Test
    void commentsValidateTypeAndLength() throws Exception {
        MockHttpSession session = userWithHousehold("Sam");
        String tooLong = "x".repeat(1001);
        mvc.perform(json(post("/api/comments"), "{\"resourceType\":\"UNKNOWN\",\"resourceId\":\"%s\",\"body\":\"ok\"}".formatted(UUID.randomUUID())).session(session))
            .andExpect(status().isBadRequest());
        mvc.perform(json(post("/api/comments"), "{\"resourceType\":\"MEAL_PLAN\",\"resourceId\":\"%s\",\"body\":\"%s\"}".formatted(UUID.randomUUID(), tooLong)).session(session))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.body").exists());
    }
}