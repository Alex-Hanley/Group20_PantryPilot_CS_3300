package edu.gatech.cs3300.pantrypilot.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import edu.gatech.cs3300.pantrypilot.common.ApiException;
import edu.gatech.cs3300.pantrypilot.household.HouseholdService;
import edu.gatech.cs3300.pantrypilot.inventory.InventoryService.ItemFields;

// Unit tests with Mockito: the repository, household lookup, and event publisher are mocks,
// so these check the service's own decisions, including which events it publishes.
@ExtendWith(MockitoExtension.class)
class InventoryServiceTests {

	private final UUID userId = UUID.randomUUID();
	private final UUID householdId = UUID.randomUUID();

	@Mock
	ItemRepository items;

	@Mock
	HouseholdService households;

	@Mock
	ApplicationEventPublisher events;

	@InjectMocks
	InventoryService inventory;

	@BeforeEach
	void userBelongsToAHousehold() {
		when(households.requireHouseholdId(userId)).thenReturn(householdId);
	}

	private Item rice(String quantity) {
		return new Item(householdId, "Rice", new BigDecimal(quantity), "kg", "", "Pantry");
	}

	@Test
	void creatingAnItemPublishesAnAddedEvent() {
		when(items.saveAndFlush(any(Item.class))).thenAnswer(call -> call.getArgument(0));
		Item item = inventory.create(userId, new ItemFields("  Rice ", new BigDecimal("2.0"), "kg", null, "Pantry"));

		assertThat(item.getName()).isEqualTo("Rice");
		assertThat(item.getCategory()).isEmpty();
		ArgumentCaptor<InventoryChangedEvent> event = ArgumentCaptor.forClass(InventoryChangedEvent.class);
		verify(events).publishEvent(event.capture());
		assertThat(event.getValue()).isEqualTo(new InventoryChangedEvent(householdId, userId, item.getId(),
			InventoryAction.ADDED, "Added Rice: 2 kg"));
	}

	@Test
	void consumingPublishesTheAmountAndUnit() {
		Item item = rice("2");
		when(items.findByIdAndHouseholdId(item.getId(), householdId)).thenReturn(Optional.of(item));
		inventory.consume(userId, item.getId(), new BigDecimal("0.5"));

		assertThat(item.getQuantity()).isEqualByComparingTo("1.5");
		ArgumentCaptor<InventoryChangedEvent> event = ArgumentCaptor.forClass(InventoryChangedEvent.class);
		verify(events).publishEvent(event.capture());
		assertThat(event.getValue().message()).isEqualTo("Consumed 0.5 kg of Rice");
	}

	@Test
	void aRejectedConsumeChangesNothingAndPublishesNothing() {
		Item item = rice("1");
		when(items.findByIdAndHouseholdId(item.getId(), householdId)).thenReturn(Optional.of(item));

		assertThatThrownBy(() -> inventory.consume(userId, item.getId(), new BigDecimal("2")))
			.isInstanceOf(ApiException.class);
		assertThat(item.getQuantity()).isEqualByComparingTo("1");
		verify(items, never()).saveAndFlush(any());
		verify(events, never()).publishEvent(any());
	}

	@Test
	void anEditBasedOnAnOldVersionIsRejected() {
		Item item = rice("1"); // version is null until saved; the stored item would be at a newer version
		when(items.findByIdAndHouseholdId(item.getId(), householdId)).thenReturn(Optional.of(item));

		assertThatThrownBy(() -> inventory.update(userId, item.getId(),
			new ItemFields("Rice", BigDecimal.ONE, "kg", "", "Pantry"), 3L))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
		verify(events, never()).publishEvent(any());
	}

	@Test
	void anItemOutsideTheHouseholdIsNotFound() {
		UUID otherItem = UUID.randomUUID();
		when(items.findByIdAndHouseholdId(otherItem, householdId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> inventory.remove(userId, otherItem))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
		verify(items, never()).delete(any());
	}

}
