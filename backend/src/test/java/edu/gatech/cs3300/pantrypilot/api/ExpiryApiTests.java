package edu.gatech.cs3300.pantrypilot.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

// Best-by dates and snoozing (MMF 2) through the real API and database.
class ExpiryApiTests extends ApiTestSupport {

	private String addItem(MockHttpSession session, String name, String bestBy) throws Exception {
		String date = bestBy == null ? "" : ", \"bestBy\": \"%s\"".formatted(bestBy);
		return read(mvc.perform(json(post("/api/items"),
				"{\"name\": \"%s\", \"quantity\": 1, \"unit\": \"each\", \"location\": \"Fridge\"%s}".formatted(name, date))
				.session(session))
			.andExpect(status().isCreated()), "$.id");
	}

	private String edit(String name, String bestBy, int version) {
		String date = bestBy == null ? "null" : "\"%s\"".formatted(bestBy);
		return "{\"item\": {\"name\": \"%s\", \"quantity\": 1, \"unit\": \"each\", \"location\": \"Fridge\", \"bestBy\": %s}, \"version\": %d}"
			.formatted(name, date, version);
	}

	private int version(MockHttpSession session) throws Exception {
		return read(mvc.perform(get("/api/items").session(session)), "$[0].version");
	}

	@Test
	void aBestByDateIsSavedAndReturned() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		addItem(session, "Milk", "2026-12-01");
		addItem(session, "Rice", null);

		mvc.perform(get("/api/items").session(session))
			.andExpect(jsonPath("$[0].bestBy").value("2026-12-01"))
			.andExpect(jsonPath("$[0].snoozedUntil").doesNotExist())
			.andExpect(jsonPath("$[1].bestBy").doesNotExist());
	}

	@Test
	void anImpossibleDateIsRejected() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		mvc.perform(json(post("/api/items"),
				"{\"name\": \"Milk\", \"quantity\": 1, \"unit\": \"each\", \"location\": \"Fridge\", \"bestBy\": \"2026-02-30\"}")
				.session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Enter a valid best-by date (YYYY-MM-DD), or leave it blank."));
		mvc.perform(get("/api/items").session(session)).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void snoozingIsSavedAndRecordedInActivity() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = addItem(session, "Milk", "2026-12-01");

		mvc.perform(json(post("/api/items/{id}/snooze", id), "{\"until\": \"2026-11-30\"}").session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.snoozedUntil").value("2026-11-30"))
			.andExpect(jsonPath("$.version").value(1));

		List<String> messages = read(mvc.perform(get("/api/activity").session(session)), "$[*].message");
		assertThat(messages).containsExactly("Snoozed Milk until 2026-11-30", "Added Milk: 1 each");
	}

	@Test
	void changingTheBestByDateClearsTheSnoozeButOtherEditsKeepIt() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = addItem(session, "Milk", "2026-12-01");
		mvc.perform(json(post("/api/items/{id}/snooze", id), "{\"until\": \"2026-11-30\"}").session(session))
			.andExpect(status().isOk());

		mvc.perform(json(put("/api/items/{id}", id), edit("Whole milk", "2026-12-01", version(session))).session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.snoozedUntil").value("2026-11-30"));

		mvc.perform(json(put("/api/items/{id}", id), edit("Whole milk", "2026-12-05", version(session))).session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.bestBy").value("2026-12-05"))
			.andExpect(jsonPath("$.snoozedUntil").doesNotExist());
	}

	@Test
	void removingTheBestByDateMakesTheItemUndated() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = addItem(session, "Milk", "2026-12-01");
		mvc.perform(json(put("/api/items/{id}", id), edit("Milk", null, 0)).session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.bestBy").doesNotExist());
	}

	@Test
	void onlyDatedItemsCanBeSnoozedAndADateIsRequired() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String undated = addItem(session, "Rice", null);
		String dated = addItem(session, "Milk", "2026-12-01");

		mvc.perform(json(post("/api/items/{id}/snooze", undated), "{\"until\": \"2026-11-30\"}").session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Add a best-by date to Rice before snoozing it."));
		mvc.perform(json(post("/api/items/{id}/snooze", dated), "{}").session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Enter the date to snooze until (YYYY-MM-DD)."));
		mvc.perform(json(post("/api/items/{id}/snooze", dated), "{\"until\": \"tomorrow\"}").session(session))
			.andExpect(status().isBadRequest());

		List<String> actions = read(mvc.perform(get("/api/activity").session(session)), "$[*].action");
		assertThat(actions).containsExactly("ADDED", "ADDED");
	}

	@Test
	void anotherHouseholdCannotSnoozeAnItem() throws Exception {
		MockHttpSession alice = userWithHousehold("Alice");
		MockHttpSession bob = userWithHousehold("Bob");
		String id = addItem(alice, "Milk", "2026-12-01");

		mvc.perform(json(post("/api/items/{id}/snooze", id), "{\"until\": \"2026-11-30\"}").session(bob))
			.andExpect(status().isNotFound());
		mvc.perform(get("/api/items").session(alice)).andExpect(jsonPath("$[0].snoozedUntil").doesNotExist());
	}

}
