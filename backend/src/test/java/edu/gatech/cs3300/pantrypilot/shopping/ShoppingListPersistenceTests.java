package edu.gatech.cs3300.pantrypilot.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;

import edu.gatech.cs3300.pantrypilot.TestcontainersConfiguration;
import edu.gatech.cs3300.pantrypilot.auth.AppUser;
import edu.gatech.cs3300.pantrypilot.auth.UserRepository;
import edu.gatech.cs3300.pantrypilot.common.ApiException;
import edu.gatech.cs3300.pantrypilot.household.HouseholdService;
import edu.gatech.cs3300.pantrypilot.shopping.ShoppingListService.LineDraft;

// The shopping list is written to PostgreSQL and read back in a later transaction, so a
// passing test means the quantity and unit were actually stored.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ShoppingListPersistenceTests {

	@Autowired
	ShoppingListService lists;

	@Autowired
	UserRepository users;

	@Autowired
	HouseholdService households;

	@Test
	void aLineSurvivesAReloadWithItsQuantityAndUnit() {
		UUID ada = member("ada-" + UUID.randomUUID() + "@example.com", "Ada");
		ShoppingList list = lists.create(ada);
		lists.addLine(ada, list.getId(), new LineDraft(" Chicken   Thigh ", new BigDecimal("1.500000"), "lb", LineSource.PLAN, null));
		lists.addLine(ada, list.getId(), new LineDraft("paper towels", new BigDecimal("2"), "pack", LineSource.EXTRA, "  "));

		var reloaded = lists.lines(ada, list.getId());

		assertThat(reloaded).hasSize(2);
		assertThat(reloaded.get(0).getName()).isEqualTo("chicken thigh");
		assertThat(reloaded.get(0).getQuantity()).isEqualByComparingTo("1.5");
		assertThat(reloaded.get(0).getUnit()).isEqualTo("lb");
		assertThat(reloaded.get(0).getSource()).isEqualTo(LineSource.PLAN);
		assertThat(reloaded.get(0).getConversionIssue()).isNull();
		assertThat(reloaded.get(0).getPosition()).isZero();
		assertThat(reloaded.get(1).getUnit()).isEqualTo("pack");
		assertThat(reloaded.get(1).getSource()).isEqualTo(LineSource.EXTRA);
		assertThat(reloaded.get(1).getPosition()).isEqualTo(1);
	}

	@Test
	void anotherHouseholdCannotReadTheList() {
		UUID ada = member("ada-" + UUID.randomUUID() + "@example.com", "Ada");
		UUID bob = member("bob-" + UUID.randomUUID() + "@example.com", "Bob");
		ShoppingList list = lists.create(ada);
		lists.addLine(ada, list.getId(), new LineDraft("rice", new BigDecimal("2"), "cup", LineSource.PLAN, null));

		assertThatThrownBy(() -> lists.lines(bob, list.getId()))
			.isInstanceOf(ApiException.class)
			.extracting(error -> ((ApiException) error).getStatusCode())
			.isEqualTo(HttpStatus.NOT_FOUND);
		assertThat(lists.lines(ada, list.getId())).hasSize(1);
	}

	@Test
	void aPlanLineRejectsAUnitOutsideTheContract() {
		UUID ada = member("ada-" + UUID.randomUUID() + "@example.com", "Ada");
		ShoppingList list = lists.create(ada);

		assertThatThrownBy(() -> lists.addLine(ada, list.getId(),
			new LineDraft("cilantro", BigDecimal.ONE, "bunch", LineSource.PLAN, null)))
			.isInstanceOf(ApiException.class)
			.hasMessageContaining("Plan ingredients must use one of");
		assertThat(lists.lines(ada, list.getId())).isEmpty();
	}

	@Test
	void aSubmissionIdIsStoredOnce() {
		UUID ada = member("ada-" + UUID.randomUUID() + "@example.com", "Ada");
		ShoppingList list = lists.create(ada);

		ShoppingList recorded = lists.recordSubmission(ada, list.getId(), " purchase-1 ");
		assertThat(recorded.getSubmissionId()).isEqualTo("purchase-1");
		assertThat(lists.recordSubmission(ada, list.getId(), "purchase-1").getSubmissionId()).isEqualTo("purchase-1");
		assertThatThrownBy(() -> lists.recordSubmission(ada, list.getId(), "purchase-2"))
			.isInstanceOf(ApiException.class)
			.extracting(error -> ((ApiException) error).getStatusCode())
			.isEqualTo(HttpStatus.CONFLICT);
	}

	private UUID member(String email, String name) {
		AppUser user = users.save(new AppUser(email, name, "not-a-login"));
		households.create(user.getId(), name + "'s home");
		return user.getId();
	}

}
