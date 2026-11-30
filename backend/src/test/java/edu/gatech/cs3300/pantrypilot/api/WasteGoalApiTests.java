package edu.gatech.cs3300.pantrypilot.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

// The monthly waste goal through the real API and database.
class WasteGoalApiTests extends ApiTestSupport {

	private void discard(MockHttpSession session, String cost) throws Exception {
		String id = read(mvc.perform(json(post("/api/items"),
				"{\"name\": \"Milk\", \"quantity\": 5, \"unit\": \"gal\", \"location\": \"Fridge\"}").session(session))
			.andExpect(status().isCreated()), "$.id");
		mvc.perform(json(post("/api/items/{id}/discard", id), "{\"amount\": 1, \"reason\": \"expired\", \"cost\": %s}".formatted(cost))
			.session(session)).andExpect(status().isOk());
	}

	@Test
	void aHouseholdStartsWithoutAGoal() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		mvc.perform(get("/api/waste/goal").session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.monthlyLimit").doesNotExist())
			.andExpect(jsonPath("$.progress").doesNotExist());
	}

	@Test
	void settingAGoalReturnsThisMonthsProgress() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		discard(session, "8.5");
		LocalDate today = LocalDate.now(ZoneOffset.UTC);

		mvc.perform(json(put("/api/waste/goal").param("zone", "UTC"), "{\"monthlyLimit\": 10}").session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.monthlyLimit").value(10.0))
			.andExpect(jsonPath("$.progress.month").value(today.toString().substring(0, 7)))
			.andExpect(jsonPath("$.progress.spent").value(8.5))
			.andExpect(jsonPath("$.progress.remaining").value(1.5))
			.andExpect(jsonPath("$.progress.status").value("near"))
			.andExpect(jsonPath("$.progress.daysLeft").value(today.lengthOfMonth() - today.getDayOfMonth() + 1));

		mvc.perform(get("/api/waste/goal").param("zone", "UTC").session(session))
			.andExpect(jsonPath("$.monthlyLimit").value(10.0))
			.andExpect(jsonPath("$.progress.spent").value(8.5));
	}

	@Test
	void changingAndRemovingTheGoalIsRecordedInActivity() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		mvc.perform(json(put("/api/waste/goal"), "{\"monthlyLimit\": 25}").session(session)).andExpect(status().isOk());
		mvc.perform(json(put("/api/waste/goal"), "{\"monthlyLimit\": 12.345}").session(session))
			.andExpect(jsonPath("$.monthlyLimit").value(12.35))
			.andExpect(jsonPath("$.progress.status").value("on-track"));
		mvc.perform(withCsrf(delete("/api/waste/goal")).session(session)).andExpect(status().isNoContent());
		mvc.perform(get("/api/waste/goal").session(session)).andExpect(jsonPath("$.monthlyLimit").doesNotExist());
		// Removing a goal that is not there changes nothing.
		mvc.perform(withCsrf(delete("/api/waste/goal")).session(session)).andExpect(status().isNoContent());

		List<String> messages = read(mvc.perform(get("/api/activity").session(session)), "$[*].message");
		assertThat(messages).containsExactly("Removed the monthly waste goal", "Set the monthly waste goal to $12.35",
			"Set the monthly waste goal to $25.00");
		mvc.perform(get("/api/activity").session(session))
			.andExpect(jsonPath("$[0].action").value("WASTE_GOAL"))
			.andExpect(jsonPath("$[0].actorName").value("Sam"));
	}

	@Test
	void anInvalidLimitIsRejectedAndKeepsTheOldGoal() throws Exception {
		MockHttpSession session = userWithHousehold("Sam");
		mvc.perform(json(put("/api/waste/goal"), "{\"monthlyLimit\": 25}").session(session)).andExpect(status().isOk());
		mvc.perform(json(put("/api/waste/goal"), "{\"monthlyLimit\": -1}").session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Enter a monthly limit of zero dollars or more."));
		mvc.perform(json(put("/api/waste/goal"), "{}").session(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Enter a monthly limit of zero dollars or more."));
		mvc.perform(get("/api/waste/goal").session(session)).andExpect(jsonPath("$.monthlyLimit").value(25.0));
	}

	@Test
	void eachHouseholdHasItsOwnGoal() throws Exception {
		MockHttpSession alice = userWithHousehold("Alice");
		MockHttpSession bob = userWithHousehold("Bob");
		mvc.perform(json(put("/api/waste/goal"), "{\"monthlyLimit\": 25}").session(alice)).andExpect(status().isOk());
		discard(alice, "30");

		mvc.perform(get("/api/waste/goal").session(bob)).andExpect(jsonPath("$.monthlyLimit").doesNotExist());
		mvc.perform(json(put("/api/waste/goal"), "{\"monthlyLimit\": 5}").session(bob))
			.andExpect(jsonPath("$.progress.spent").value(0.0))
			.andExpect(jsonPath("$.progress.status").value("on-track"));
		mvc.perform(withCsrf(delete("/api/waste/goal")).session(bob)).andExpect(status().isNoContent());
		mvc.perform(get("/api/waste/goal").session(alice))
			.andExpect(jsonPath("$.monthlyLimit").value(25.0))
			.andExpect(jsonPath("$.progress.status").value("over"));
	}

}
