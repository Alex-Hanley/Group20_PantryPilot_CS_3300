package edu.gatech.cs3300.pantrypilot.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;

import edu.gatech.cs3300.pantrypilot.inventory.DiscardReason;
import edu.gatech.cs3300.pantrypilot.waste.Discard;
import edu.gatech.cs3300.pantrypilot.waste.DiscardRepository;

// Discarding food through the real API and database: stock, history, and the structured
// discard record must change together, or not at all.
class DiscardApiTests extends ApiTestSupport {

	@Autowired
	DiscardRepository discardRepository;

	private String addMilk(MockHttpSession session) throws Exception {
		return read(mvc.perform(json(post("/api/items"),
				"{\"name\": \"Milk\", \"quantity\": 2, \"unit\": \"gal\", \"category\": \"Dairy\", \"location\": \"Fridge\"}")
				.session(session))
			.andExpect(status().isCreated()), "$.id");
	}

	private List<Discard> discardsOf(MockHttpSession session) throws Exception {
		String householdId = read(mvc.perform(get("/api/households/current").session(session)), "$.id");
		return discardRepository.findByHouseholdIdOrderByCreatedAtDesc(UUID.fromString(householdId));
	}

	private List<String> activity(MockHttpSession session) throws Exception {
		return read(mvc.perform(get("/api/activity").session(session)), "$[*].message");
	}

	@Test
	void aDiscardTakesStockAndIsRecordedForHistoryAndAnalytics() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = addMilk(session);

		mvc.perform(json(post("/api/items/{id}/discard", id), "{\"amount\": 0.5, \"reason\": \"spoiled\", \"cost\": 1.239}")
				.session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.quantity").value(1.5))
			.andExpect(jsonPath("$.version").value(1));

		assertThat(activity(session)).containsExactly("Discarded 0.5 gal of Milk (Spoiled)", "Added Milk: 2 gal");
		List<Discard> discards = discardsOf(session);
		assertThat(discards).hasSize(1);
		Discard discard = discards.getFirst();
		assertThat(discard.getItemId()).isEqualTo(UUID.fromString(id));
		assertThat(discard.getItemName()).isEqualTo("Milk");
		assertThat(discard.getQuantity()).isEqualByComparingTo("0.5");
		assertThat(discard.getUnit()).isEqualTo("gal");
		assertThat(discard.getCategory()).isEqualTo("Dairy");
		assertThat(discard.getReason()).isEqualTo(DiscardReason.SPOILED);
		assertThat(discard.getCost()).isEqualByComparingTo("1.24");
	}

	@Test
	void aMissingCostIsSavedAsNotRecorded() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = addMilk(session);
		mvc.perform(json(post("/api/items/{id}/discard", id), "{\"amount\": 2, \"reason\": \"expired\"}").session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.quantity").value(0));
		assertThat(discardsOf(session).getFirst().getCost()).isNull();
	}

	@Test
	void aRejectedDiscardChangesNothing() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = addMilk(session);

		mvc.perform(json(post("/api/items/{id}/discard", id), "{\"amount\": 3, \"reason\": \"expired\"}").session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Cannot discard more than 2 gal of Milk."));
		mvc.perform(json(post("/api/items/{id}/discard", id), "{\"amount\": 0, \"reason\": \"expired\"}").session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Enter a positive amount to discard."));
		mvc.perform(json(post("/api/items/{id}/discard", id), "{\"amount\": 1, \"reason\": \"dropped\"}").session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Choose a discard reason: expired, spoiled, leftovers, or other."));
		mvc.perform(json(post("/api/items/{id}/discard", id), "{\"amount\": 1, \"reason\": \"other\", \"cost\": -1}").session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Enter an estimated cost of zero or more, or leave it blank."));
		mvc.perform(json(post("/api/items/{id}/discard", id), "{\"reason\": \"other\"}").session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.amount").exists());

		mvc.perform(get("/api/items").session(session)).andExpect(jsonPath("$[0].quantity").value(2));
		assertThat(activity(session)).containsExactly("Added Milk: 2 gal");
		assertThat(discardsOf(session)).isEmpty();
	}

	@Test
	void theRecordKeepsTheItemDetailsFromTheTimeOfTheDiscard() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		String id = addMilk(session);
		mvc.perform(json(post("/api/items/{id}/discard", id), "{\"amount\": 1, \"reason\": \"leftovers\", \"cost\": 0}")
			.session(session)).andExpect(status().isOk());
		mvc.perform(withCsrf(delete("/api/items/{id}", id)).session(session)).andExpect(status().isNoContent());

		Discard discard = discardsOf(session).getFirst();
		assertThat(discard.getItemName()).isEqualTo("Milk");
		assertThat(discard.getReason()).isEqualTo(DiscardReason.LEFTOVERS);
		assertThat(discard.getCost()).isEqualByComparingTo("0");
	}

	@Test
	void anotherHouseholdCannotDiscardAnItem() throws Exception {
		MockHttpSession alice = userWithHousehold("Alice");
		MockHttpSession bob = userWithHousehold("Bob");
		String id = addMilk(alice);

		mvc.perform(json(post("/api/items/{id}/discard", id), "{\"amount\": 1, \"reason\": \"expired\"}").session(bob))
			.andExpect(status().isNotFound());
		mvc.perform(get("/api/items").session(alice)).andExpect(jsonPath("$[0].quantity").value(2));
		assertThat(discardsOf(alice)).isEmpty();
		assertThat(discardsOf(bob)).isEmpty();
	}

}
