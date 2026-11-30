package edu.gatech.cs3300.pantrypilot.waste;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import edu.gatech.cs3300.pantrypilot.inventory.DiscardReason;
import edu.gatech.cs3300.pantrypilot.inventory.ItemDiscardedEvent;
import edu.gatech.cs3300.pantrypilot.waste.WasteSummary.Filter;
import edu.gatech.cs3300.pantrypilot.waste.WasteSummary.GoalProgress;
import edu.gatech.cs3300.pantrypilot.waste.WasteSummary.Result;
import edu.gatech.cs3300.pantrypilot.waste.WasteSummary.Row;

// White-box tests for the waste calculations: filters, time zones, grouping, and ordering.
// No Spring or database; discards are built directly.
class WasteSummaryTests {

	private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
	private static final ZoneId UTC = ZoneId.of("UTC");

	private static Discard discard(String name, String category, DiscardReason reason, String cost, String time) {
		ItemDiscardedEvent event = new ItemDiscardedEvent(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), name,
			new BigDecimal("1.500000"), "each", category, reason, cost == null ? null : new BigDecimal(cost));
		return new Discard(event, Instant.parse(time));
	}

	// Nov 30 at 11 p.m. in New York is already Dec 1 in UTC.
	private final Discard lateMilk = discard("Milk", "Dairy", DiscardReason.EXPIRED, "4.00", "2026-12-01T04:00:00Z");
	private final Discard bread = discard("Bread", "", DiscardReason.SPOILED, "2.50", "2026-11-10T15:00:00Z");
	private final Discard cheese = discard("Cheese", "Dairy", DiscardReason.SPOILED, null, "2026-11-20T15:00:00Z");
	private final Discard soup = discard("Soup", "Leftovers", DiscardReason.LEFTOVERS, "1.25", "2026-12-05T15:00:00Z");
	private final List<Discard> all = List.of(bread, lateMilk, cheese, soup);

	@Test
	void withoutFiltersEverythingIsCountedNewestFirst() {
		Result result = WasteSummary.summarize(all, Filter.NONE, NEW_YORK);

		assertThat(result.recorded()).isEqualTo(4);
		assertThat(result.count()).isEqualTo(4);
		assertThat(result.cost()).isEqualByComparingTo("7.75");
		assertThat(result.uncosted()).isEqualTo(1);
		assertThat(result.events()).extracting(WasteSummary.Entry::itemName).containsExactly("Soup", "Milk", "Cheese", "Bread");
		assertThat(result.events().getFirst().quantity().toPlainString()).isEqualTo("1.5");
		assertThat(result.categories()).containsExactly("Dairy", "Leftovers", "Uncategorized");
	}

	@Test
	void monthsFollowTheViewersTimeZone() {
		List<Row> newYork = WasteSummary.summarize(all, Filter.NONE, NEW_YORK).byMonth();
		assertThat(newYork).containsExactly(
			new Row("2026-11", "Nov 2026", 3, new BigDecimal("6.50")),
			new Row("2026-12", "Dec 2026", 1, new BigDecimal("1.25")));

		List<Row> utc = WasteSummary.summarize(all, Filter.NONE, UTC).byMonth();
		assertThat(utc).extracting(Row::count).containsExactly(2L, 2L);
	}

	@Test
	void dateFiltersAreInclusiveLocalDates() {
		Filter november30 = new Filter(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 30), null, null);
		assertThat(WasteSummary.summarize(all, november30, NEW_YORK).events()).extracting(WasteSummary.Entry::itemName)
			.containsExactly("Milk");
		assertThat(WasteSummary.summarize(all, november30, UTC).count()).isZero();

		Filter fromNov20 = new Filter(LocalDate.of(2026, 11, 20), null, null, null);
		assertThat(WasteSummary.summarize(all, fromNov20, NEW_YORK).count()).isEqualTo(3);
		Filter toNov20 = new Filter(null, LocalDate.of(2026, 11, 20), null, null);
		assertThat(WasteSummary.summarize(all, toNov20, NEW_YORK).count()).isEqualTo(2);
	}

	@Test
	void aBackwardsDateRangeMatchesNothing() {
		Filter backwards = new Filter(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 11, 1), null, null);
		Result result = WasteSummary.summarize(all, backwards, NEW_YORK);
		assertThat(result.count()).isZero();
		assertThat(result.cost()).isEqualByComparingTo("0");
		assertThat(result.recorded()).isEqualTo(4);
	}

	@Test
	void categoryAndReasonFiltersCombine() {
		Result dairy = WasteSummary.summarize(all, new Filter(null, null, "Dairy", null), NEW_YORK);
		assertThat(dairy.count()).isEqualTo(2);
		assertThat(dairy.categories()).hasSize(3);

		Result uncategorized = WasteSummary.summarize(all, new Filter(null, null, "Uncategorized", null), NEW_YORK);
		assertThat(uncategorized.events()).extracting(WasteSummary.Entry::itemName).containsExactly("Bread");

		Result spoiledDairy = WasteSummary.summarize(all, new Filter(null, null, "Dairy", DiscardReason.SPOILED), NEW_YORK);
		assertThat(spoiledDairy.events()).extracting(WasteSummary.Entry::itemName).containsExactly("Cheese");
		assertThat(spoiledDairy.cost()).isEqualByComparingTo("0");
		assertThat(spoiledDairy.uncosted()).isEqualTo(1);
	}

	@Test
	void breakdownsAreOrderedByCostThenCountThenName() {
		Result result = WasteSummary.summarize(all, Filter.NONE, NEW_YORK);
		assertThat(result.byCategory()).containsExactly(
			new Row("Dairy", "Dairy", 2, new BigDecimal("4.00")),
			new Row("Uncategorized", "Uncategorized", 1, new BigDecimal("2.50")),
			new Row("Leftovers", "Leftovers", 1, new BigDecimal("1.25")));
		assertThat(result.byReason()).containsExactly(
			new Row("expired", "Expired", 1, new BigDecimal("4.00")),
			new Row("spoiled", "Spoiled", 2, new BigDecimal("2.50")),
			new Row("leftovers", "Uneaten leftovers", 1, new BigDecimal("1.25")));

		Discard a = discard("A", "Beta", DiscardReason.OTHER, "1.00", "2026-11-01T15:00:00Z");
		Discard b = discard("B", "Alpha", DiscardReason.OTHER, "1.00", "2026-11-01T15:00:00Z");
		assertThat(WasteSummary.summarize(List.of(a, b), Filter.NONE, UTC).byCategory()).extracting(Row::label)
			.containsExactly("Alpha", "Beta");
	}

	@Test
	void anEmptyHouseholdHasAnEmptySummary() {
		Result result = WasteSummary.summarize(List.of(), Filter.NONE, UTC);
		assertThat(result.recorded()).isZero();
		assertThat(result.cost()).isEqualByComparingTo("0").hasScaleOf(2);
		assertThat(result.byMonth()).isEmpty();
		assertThat(result.categories()).isEmpty();
	}

	@Test
	void labelsMatchTheFrontend() {
		assertThat(WasteSummary.monthLabel("2026-09")).isEqualTo("Sep 2026");
		assertThat(WasteSummary.categoryLabel("")).isEqualTo("Uncategorized");
		assertThat(WasteSummary.categoryLabel("  ")).isEqualTo("Uncategorized");
		assertThat(WasteSummary.categoryLabel("Dairy")).isEqualTo("Dairy");
	}

	@Test
	void goalProgressCountsThisMonthInTheViewersTimeZone() {
		// Today is Nov 30 in New York: Milk (Nov 30 in New York) counts, Soup (December) does not.
		GoalProgress progress = WasteSummary.goalProgress(all, new BigDecimal("10.00"), LocalDate.of(2026, 11, 30), NEW_YORK);
		assertThat(progress.month()).isEqualTo("2026-11");
		assertThat(progress.spent()).isEqualByComparingTo("6.50");
		assertThat(progress.remaining()).isEqualByComparingTo("3.50");
		assertThat(progress.status()).isEqualTo("on-track");
		assertThat(progress.uncosted()).isEqualTo(1);
		assertThat(progress.daysLeft()).isEqualTo(1);
		assertThat(progress.previousMonth()).isEqualTo("2026-10");
		assertThat(progress.previousSpent()).isEqualByComparingTo("0");

		GoalProgress december = WasteSummary.goalProgress(all, new BigDecimal("10.00"), LocalDate.of(2026, 12, 1), NEW_YORK);
		assertThat(december.spent()).isEqualByComparingTo("1.25");
		assertThat(december.previousSpent()).isEqualByComparingTo("6.50");
		assertThat(december.daysLeft()).isEqualTo(31);
	}

	@ParameterizedTest
	@CsvSource({ "10.00, on-track", "8.13, on-track", "8.12, near", "6.50, near", "6.49, over", "0, over" })
	void goalStatusTurnsNearAt80PercentAndOverAboveTheLimit(String limit, String status) {
		// Spent in November (New York) is $6.50.
		assertThat(WasteSummary.goalProgress(all, new BigDecimal(limit), LocalDate.of(2026, 11, 15), NEW_YORK).status())
			.isEqualTo(status);
	}

	@Test
	void aZeroLimitWithNothingSpentIsOnTrackAndRemainingNeverGoesNegative() {
		GoalProgress empty = WasteSummary.goalProgress(List.of(), BigDecimal.ZERO, LocalDate.of(2026, 2, 10), UTC);
		assertThat(empty.status()).isEqualTo("on-track");
		assertThat(empty.daysLeft()).isEqualTo(19);
		assertThat(WasteSummary.goalProgress(all, new BigDecimal("1.00"), LocalDate.of(2026, 11, 15), NEW_YORK).remaining())
			.isEqualByComparingTo("0");
	}

	@Test
	void januaryComparesWithDecemberOfTheYearBefore() {
		GoalProgress january = WasteSummary.goalProgress(all, BigDecimal.TEN, LocalDate.of(2027, 1, 5), NEW_YORK);
		assertThat(january.previousMonth()).isEqualTo("2026-12");
		assertThat(january.previousSpent()).isEqualByComparingTo("1.25");
	}

}
