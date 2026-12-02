package edu.gatech.cs3300.pantrypilot.waste;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;

import edu.gatech.cs3300.pantrypilot.inventory.DiscardReason;

// Waste analytics (MMF 5), calculated from the immutable discard records and nothing else,
// so a summary can never drift from the facts. The rules match summarizeWaste in
// src/waste.ts. Free of Spring and the database so it can be unit tested directly.
//
// Discards are stored with a UTC timestamp; date filters and months use the viewer's
// calendar date in their time zone, so a discard at 11 p.m. in New York on Nov 30 counts
// in November even though it is already December 1 in UTC.
public final class WasteSummary {

	// from and to are inclusive calendar dates, or null for no limit. category is the
	// label shown to users ("Uncategorized" for items without one), or null for all.
	public record Filter(LocalDate from, LocalDate to, String category, DiscardReason reason) {

		public static final Filter NONE = new Filter(null, null, null, null);
	}

	public record Row(String key, String label, long count, BigDecimal cost) {
	}

	// reason is the API code (expired, spoiled, leftovers, other). cost is null when not recorded.
	public record Entry(UUID id, UUID itemId, String itemName, BigDecimal quantity, String unit, String category,
			String reason, BigDecimal cost, Instant time) {
	}

	// recorded counts every discard in the household, before filtering; categories lists
	// every category label ever used, for the filter's choices.
	public record Result(long recorded, long count, BigDecimal cost, long uncosted, List<Row> byMonth,
			List<Row> byCategory, List<Row> byReason, List<Entry> events, List<String> categories) {
	}

	// Progress toward the monthly goal for the month containing today. status is on-track,
	// near (at least 80% of a limit above zero), or over. daysLeft counts today.
	public record GoalProgress(String month, BigDecimal spent, BigDecimal limit, BigDecimal remaining, String status,
			long uncosted, int daysLeft, String previousMonth, BigDecimal previousSpent) {
	}

	static final String UNCATEGORIZED = "Uncategorized";

	// Share of the limit at which progress turns from "on track" to "close to the limit".
	static final BigDecimal WARNING_SHARE = new BigDecimal("0.8");

	private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

	// Most costly first, then most frequent, then alphabetical, so the order is stable.
	private static final Comparator<Row> BY_IMPACT = Comparator.comparing(Row::cost).reversed()
		.thenComparing(Comparator.comparingLong(Row::count).reversed())
		.thenComparing(Row::label);

	private WasteSummary() {
	}

	public static String categoryLabel(String category) {
		return category == null || category.isBlank() ? UNCATEGORIZED : category;
	}

	// "2026-11" becomes "Nov 2026".
	public static String monthLabel(String month) {
		return Month.of(Integer.parseInt(month.substring(5, 7))).getDisplayName(TextStyle.SHORT, Locale.US) + " " + month.substring(0, 4);
	}

	public static LocalDate localDay(Discard discard, ZoneId zone) {
		return LocalDate.ofInstant(discard.getCreatedAt(), zone);
	}

	public static boolean matches(Discard discard, Filter filter, ZoneId zone) {
		LocalDate day = localDay(discard, zone);
		return (filter.from() == null || !day.isBefore(filter.from()))
			&& (filter.to() == null || !day.isAfter(filter.to()))
			&& (filter.category() == null || categoryLabel(discard.getCategory()).equals(filter.category()))
			&& (filter.reason() == null || discard.getReason() == filter.reason());
	}

	// Total estimated cost, counting discards without a cost as $0, to the cent.
	public static BigDecimal totalCost(List<Discard> discards) {
		return discards.stream().map(Discard::getCost).filter(Objects::nonNull)
			.reduce(ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
	}

	public static Result summarize(List<Discard> all, Filter filter, ZoneId zone) {
		List<Discard> matching = all.stream()
			.filter(discard -> matches(discard, filter, zone))
			.sorted(Comparator.comparing(Discard::getCreatedAt).reversed())
			.toList();

		List<Row> byMonth = group(matching, d -> localDay(d, zone).toString().substring(0, 7), WasteSummary::monthLabel);
		byMonth.sort(Comparator.comparing(Row::key));
		List<Row> byCategory = group(matching, d -> categoryLabel(d.getCategory()), Function.identity());
		byCategory.sort(BY_IMPACT);
		List<Row> byReason = group(matching, d -> d.getReason().code(), code -> reasonLabel(code));
		byReason.sort(BY_IMPACT);

		List<Entry> events = matching.stream().map(d -> new Entry(d.getId(), d.getItemId(), d.getItemName(),
			d.getQuantity().stripTrailingZeros(), d.getUnit(), d.getCategory(), d.getReason().code(), d.getCost(),
			d.getCreatedAt())).toList();
		List<String> categories = List.copyOf(new TreeSet<>(all.stream().map(d -> categoryLabel(d.getCategory())).toList()));
		long uncosted = matching.stream().filter(d -> d.getCost() == null).count();

		return new Result(all.size(), matching.size(), totalCost(matching), uncosted, List.copyOf(byMonth),
			List.copyOf(byCategory), List.copyOf(byReason), events, categories);
	}

	// The rules match goalProgress in src/waste.ts. Filters never apply to the goal.
	public static GoalProgress goalProgress(List<Discard> all, BigDecimal limit, LocalDate today, ZoneId zone) {
		YearMonth month = YearMonth.from(today);
		YearMonth previous = month.minusMonths(1);
		List<Discard> thisMonth = all.stream().filter(d -> YearMonth.from(localDay(d, zone)).equals(month)).toList();
		List<Discard> lastMonth = all.stream().filter(d -> YearMonth.from(localDay(d, zone)).equals(previous)).toList();
		BigDecimal spent = totalCost(thisMonth);
		BigDecimal remaining = limit.subtract(spent).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
		String status = spent.compareTo(limit) > 0 ? "over"
			: limit.signum() > 0 && spent.compareTo(limit.multiply(WARNING_SHARE)) >= 0 ? "near"
			: "on-track";
		return new GoalProgress(month.toString(), spent, limit, remaining, status,
			thisMonth.stream().filter(d -> d.getCost() == null).count(),
			month.lengthOfMonth() - today.getDayOfMonth() + 1, previous.toString(), totalCost(lastMonth));
	}

	private static String reasonLabel(String code) {
		return DiscardReason.fromCode(code).label();
	}

	private static List<Row> group(List<Discard> discards, Function<Discard, String> keyOf, Function<String, String> labelOf) {
		Map<String, List<Discard>> groups = new LinkedHashMap<>();
		for (Discard discard : discards) {
			groups.computeIfAbsent(keyOf.apply(discard), key -> new ArrayList<>()).add(discard);
		}
		List<Row> rows = new ArrayList<>();
		groups.forEach((key, members) -> rows.add(new Row(key, labelOf.apply(key), members.size(), totalCost(members))));
		return rows;
	}

}
