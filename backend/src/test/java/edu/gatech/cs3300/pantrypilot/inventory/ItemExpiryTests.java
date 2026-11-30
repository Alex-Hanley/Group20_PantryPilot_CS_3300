package edu.gatech.cs3300.pantrypilot.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;

// White-box tests for the snooze rule in Item.update: no Spring or database.
class ItemExpiryTests {

	private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
	private static final LocalDate NOV_30 = LocalDate.of(2026, 11, 30);

	private Item snoozedMilk() {
		Item item = new Item(UUID.randomUUID(), "Milk", BigDecimal.ONE, "each", "", "Fridge", DEC_1);
		item.snoozeUntil(NOV_30);
		return item;
	}

	@Test
	void aNewItemIsNotSnoozed() {
		Item item = new Item(UUID.randomUUID(), "Milk", BigDecimal.ONE, "each", "", "Fridge", DEC_1);
		assertThat(item.getBestBy()).isEqualTo(DEC_1);
		assertThat(item.getSnoozedUntil()).isNull();
	}

	@Test
	void anEditWithTheSameDateKeepsTheSnooze() {
		Item item = snoozedMilk();
		item.update("Whole milk", BigDecimal.TWO, "each", "Dairy", "Fridge", LocalDate.of(2026, 12, 1));
		assertThat(item.getSnoozedUntil()).isEqualTo(NOV_30);
	}

	@Test
	void aNewDateClearsTheSnooze() {
		Item item = snoozedMilk();
		item.update("Milk", BigDecimal.ONE, "each", "", "Fridge", DEC_1.plusDays(3));
		assertThat(item.getSnoozedUntil()).isNull();
	}

	@Test
	void removingTheDateClearsTheSnooze() {
		Item item = snoozedMilk();
		item.update("Milk", BigDecimal.ONE, "each", "", "Fridge", null);
		assertThat(item.getBestBy()).isNull();
		assertThat(item.getSnoozedUntil()).isNull();
	}

	@Test
	void theOldConstructorMakesAnUndatedItem() {
		assertThat(new Item(UUID.randomUUID(), "Rice", BigDecimal.ONE, "kg", "", "Pantry").getBestBy()).isNull();
	}

}
