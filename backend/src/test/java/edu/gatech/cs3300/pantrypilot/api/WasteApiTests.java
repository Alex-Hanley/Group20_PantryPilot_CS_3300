package edu.gatech.cs3300.pantrypilot.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

// Waste summaries through the real API and database.
class WasteApiTests extends ApiTestSupport {

	private void addAndDiscard(MockHttpSession session, String name, String category, String reason, String cost) throws Exception {
		String id = read(mvc.perform(json(post("/api/items"),
				"{\"name\": \"%s\", \"quantity\": 5, \"unit\": \"each\", \"category\": \"%s\", \"location\": \"Fridge\"}"
					.formatted(name, category)).session(session))
			.andExpect(status().isCreated()), "$.id");
		String costField = cost == null ? "" : ", \"cost\": " + cost;
		mvc.perform(json(post("/api/items/{id}/discard", id), "{\"amount\": 1, \"reason\": \"%s\"%s}".formatted(reason, costField))
			.session(session)).andExpect(status().isOk());
	}

	@Test
	void theSummaryTotalsAndGroupsTheHouseholdsDiscards() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		addAndDiscard(session, "Milk", "Dairy", "expired", "4");
		addAndDiscard(session, "Cheese", "Dairy", "spoiled", null);
		addAndDiscard(session, "Bread", "", "spoiled", "2.5");

		mvc.perform(get("/api/waste/summary").param("zone", "UTC").session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.recorded").value(3))
			.andExpect(jsonPath("$.count").value(3))
			.andExpect(jsonPath("$.cost").value(6.5))
			.andExpect(jsonPath("$.uncosted").value(1))
			.andExpect(jsonPath("$.byMonth.length()").value(1))
			.andExpect(jsonPath("$.byCategory[0].label").value("Dairy"))
			.andExpect(jsonPath("$.byCategory[0].count").value(2))
			.andExpect(jsonPath("$.byCategory[1].label").value("Uncategorized"))
			.andExpect(jsonPath("$.byReason[0].key").value("expired"))
			.andExpect(jsonPath("$.byReason[1].label").value("Spoiled"))
			.andExpect(jsonPath("$.byReason[1].count").value(2))
			.andExpect(jsonPath("$.events[0].itemName").value("Bread"))
			.andExpect(jsonPath("$.events[0].reason").value("spoiled"))
			.andExpect(jsonPath("$.events[0].quantity").value(1))
			.andExpect(jsonPath("$.events[1].cost").doesNotExist())
			.andExpect(jsonPath("$.categories[0]").value("Dairy"))
			.andExpect(jsonPath("$.categories[1]").value("Uncategorized"));
	}

	@Test
	void filtersNarrowTheSummary() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		addAndDiscard(session, "Milk", "Dairy", "expired", "4");
		addAndDiscard(session, "Bread", "", "spoiled", "2.5");
		String today = LocalDate.now(ZoneOffset.UTC).toString();
		String tomorrow = LocalDate.now(ZoneOffset.UTC).plusDays(1).toString();

		mvc.perform(get("/api/waste/summary").param("category", "Dairy").param("zone", "UTC").session(session))
			.andExpect(jsonPath("$.count").value(1))
			.andExpect(jsonPath("$.events[0].itemName").value("Milk"));
		mvc.perform(get("/api/waste/summary").param("reason", "spoiled").param("category", "Uncategorized").session(session))
			.andExpect(jsonPath("$.count").value(1))
			.andExpect(jsonPath("$.events[0].itemName").value("Bread"));
		mvc.perform(get("/api/waste/summary").param("from", today).param("to", today).param("zone", "UTC").session(session))
			.andExpect(jsonPath("$.count").value(2));
		mvc.perform(get("/api/waste/summary").param("from", tomorrow).param("zone", "UTC").session(session))
			.andExpect(jsonPath("$.count").value(0))
			.andExpect(jsonPath("$.recorded").value(2))
			.andExpect(jsonPath("$.categories.length()").value(2));
	}

	@Test
	void invalidFiltersAreRejectedWithAMessage() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		mvc.perform(get("/api/waste/summary").param("from", "2026-02-30").session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Enter a valid From date (YYYY-MM-DD), or leave it blank."));
		mvc.perform(get("/api/waste/summary").param("reason", "dropped").session(session))
			.andExpect(status().isBadRequest());
		mvc.perform(get("/api/waste/summary").param("zone", "Mars/Olympus").session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Unknown time zone: Mars/Olympus"));
	}

	@Test
	void householdsOnlySeeTheirOwnWaste() throws Exception {
		MockHttpSession alice = userWithHousehold("Alice");
		MockHttpSession bob = userWithHousehold("Bob");
		addAndDiscard(alice, "Milk", "Dairy", "expired", "4");

		mvc.perform(get("/api/waste/summary").session(bob))
			.andExpect(jsonPath("$.recorded").value(0))
			.andExpect(jsonPath("$.events.length()").value(0));
		mvc.perform(get("/api/waste/summary").session(alice)).andExpect(jsonPath("$.recorded").value(1));
	}

	@Test
	void theSummaryNeedsAHousehold() throws Exception {
		MockHttpSession session = register(uniqueEmail(), "correct horse battery", "Sam");
		mvc.perform(get("/api/waste/summary").session(session)).andExpect(status().isForbidden());
	}

}
