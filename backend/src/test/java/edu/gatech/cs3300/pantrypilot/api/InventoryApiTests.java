package edu.gatech.cs3300.pantrypilot.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;

class InventoryApiTests extends ApiTestSupport {

	private ResultActions addItem(MockHttpSession session, String name, String quantity, String unit) throws Exception {
		return mvc.perform(json(post("/api/items"),
			"{\"name\": \"%s\", \"quantity\": %s, \"unit\": \"%s\", \"location\": \"Pantry\"}".formatted(name, quantity, unit))
			.session(session));
	}

	private String addItemId(MockHttpSession session, String name, String quantity, String unit) throws Exception {
		return read(addItem(session, name, quantity, unit).andExpect(status().isCreated()), "$.id");
	}

	@Test
	void theInventoryNeedsAHousehold() throws Exception {
		MockHttpSession session = register(uniqueEmail(), "correct horse battery", "Sam");
		mvc.perform(get("/api/items").session(session))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.detail").value("Create a household before using the pantry."));
	}

	@Test
	void creatingAHouseholdMakesTheUserItsOwnerOnce() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		mvc.perform(get("/api/auth/me").session(session))
			.andExpect(jsonPath("$.household.name").value("Sam's home"))
			.andExpect(jsonPath("$.household.role").value("OWNER"));
		mvc.perform(get("/api/households/current").session(session))
			.andExpect(jsonPath("$.members[0].displayName").value("Sam"));
		mvc.perform(json(post("/api/households"), "{\"name\": \"Second\"}").session(session))
			.andExpect(status().isConflict());
	}

	@Test
	void theFullInventoryWorkflowIsRecordedInActivity() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = read(addItem(session, "Rice", "2", "kg")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.quantity").value(2))
			.andExpect(jsonPath("$.category").value(""))
			.andExpect(jsonPath("$.version").value(0)), "$.id");

		mvc.perform(json(post("/api/items/{id}/consume", id), "{\"amount\": 0.5}").session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.quantity").value(1.5));
		mvc.perform(json(post("/api/items/{id}/restore", id), "{\"amount\": 1}").session(session))
			.andExpect(jsonPath("$.quantity").value(2.5));
		int version = read(mvc.perform(get("/api/items").session(session)), "$[0].version");
		mvc.perform(json(put("/api/items/{id}", id),
				"{\"item\": {\"name\": \"Brown rice\", \"quantity\": 2.5, \"unit\": \"kg\", \"category\": \"Grains\", \"location\": \"Pantry\"}, \"version\": %d}"
					.formatted(version)).session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Brown rice"))
			.andExpect(jsonPath("$.version").value(version + 1));

		mvc.perform(get("/api/items").param("query", "grains").session(session)).andExpect(jsonPath("$.length()").value(1));
		mvc.perform(get("/api/items").param("query", "beans").session(session)).andExpect(jsonPath("$.length()").value(0));

		mvc.perform(withCsrf(delete("/api/items/{id}", id)).session(session)).andExpect(status().isNoContent());
		mvc.perform(get("/api/items").session(session)).andExpect(jsonPath("$.length()").value(0));

		List<String> messages = read(mvc.perform(get("/api/activity").session(session)), "$[*].message");
		assertThat(messages).containsExactly("Removed Brown rice", "Updated Brown rice: 2.5 kg", "Restored 1 kg of Rice",
			"Consumed 0.5 kg of Rice", "Added Rice: 2 kg");
		mvc.perform(get("/api/activity").session(session)).andExpect(jsonPath("$[0].actorName").value("Sam"));
	}

	@Test
	void invalidItemsAreRejectedWithAMessagePerField() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		mvc.perform(json(post("/api/items"), "{\"name\": \" \", \"quantity\": -1, \"unit\": \"kg\", \"location\": \"Pantry\"}")
				.session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.name").exists())
			.andExpect(jsonPath("$.errors.quantity").value("must be zero or more"));
		addItem(session, "Salt", "0.1234567", "kg")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.quantity").exists());
		mvc.perform(get("/api/items").session(session)).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void stockCannotGoNegative() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = addItemId(session, "Milk", "1", "gal");
		mvc.perform(json(post("/api/items/{id}/consume", id), "{\"amount\": 1.5}").session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Cannot consume more than 1 gal of Milk."));
		mvc.perform(json(post("/api/items/{id}/consume", id), "{\"amount\": 0}").session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Enter a positive amount to consume."));
		mvc.perform(get("/api/items").session(session)).andExpect(jsonPath("$[0].quantity").value(1));
		List<String> messages = read(mvc.perform(get("/api/activity").session(session)), "$[*].message");
		assertThat(messages).containsExactly("Added Milk: 1 gal");
	}

	// The frontend's floating-point defect D-4 cannot happen with exact decimals.
	@Test
	void decimalQuantitiesStayExact() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = addItemId(session, "Milk", "2.3", "L");
		mvc.perform(json(post("/api/items/{id}/consume", id), "{\"amount\": 2.2}").session(session))
			.andExpect(jsonPath("$.quantity").value(0.1));
		mvc.perform(json(post("/api/items/{id}/consume", id), "{\"amount\": 0.1}").session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.quantity").value(0));
	}

	@Test
	void anEditFromAnOutdatedVersionIsRejected() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = addItemId(session, "Rice", "2", "kg");
		String edit = "{\"item\": {\"name\": \"Rice\", \"quantity\": 5, \"unit\": \"kg\", \"location\": \"Pantry\"}, \"version\": 0}";

		// Someone consumes after the edit form was opened at version 0...
		mvc.perform(json(post("/api/items/{id}/consume", id), "{\"amount\": 1}").session(session)).andExpect(status().isOk());
		// ...so saving the form must not overwrite that change.
		mvc.perform(json(put("/api/items/{id}", id), edit).session(session))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("Rice was changed by someone else. Reload to see the latest version."));
		mvc.perform(get("/api/items").session(session)).andExpect(jsonPath("$[0].quantity").value(1));
	}

	@Test
	void householdsCannotSeeOrChangeEachOthersItems() throws Exception {
		MockHttpSession alice = userWithHousehold("Alice");
		MockHttpSession bob = userWithHousehold("Bob");
		String aliceItem = addItemId(alice, "Rice", "2", "kg");

		mvc.perform(get("/api/items").session(bob)).andExpect(jsonPath("$.length()").value(0));
		mvc.perform(json(post("/api/items/{id}/consume", aliceItem), "{\"amount\": 1}").session(bob))
			.andExpect(status().isNotFound());
		mvc.perform(json(put("/api/items/{id}", aliceItem),
				"{\"item\": {\"name\": \"Mine\", \"quantity\": 9, \"unit\": \"kg\", \"location\": \"Pantry\"}, \"version\": 0}")
				.session(bob))
			.andExpect(status().isNotFound());
		mvc.perform(withCsrf(delete("/api/items/{id}", aliceItem)).session(bob)).andExpect(status().isNotFound());
		mvc.perform(get("/api/activity").session(bob)).andExpect(jsonPath("$.length()").value(0));

		mvc.perform(get("/api/items").session(alice))
			.andExpect(jsonPath("$[0].name").value("Rice"))
			.andExpect(jsonPath("$[0].quantity").value(2));
	}

}
