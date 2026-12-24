package com.civicdesk.reporting;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.civicdesk.organization.UnitRef;

/**
 * The lines reports are made of. Every line says what it is about twice: {@code key} is what a
 * program uses (the name the API has for a stage or kind, or the id of a department, location
 * or asset) and {@code name} is what a person reads. Both are empty on the line for records
 * that have none: cases of no department, say.
 *
 * <p>Within a report, lines come with the most first, then by name. Only what there is
 * something to count for is listed.
 */
final class Lines {

	private Lines() {
	}

	/** One number. */
	record Count(String key, String name, long count) {

		static final Comparator<Count> MOST_FIRST = Comparator.comparingLong(Count::count)
			.reversed()
			.thenComparing(Count::name, Comparator.nullsLast(Comparator.naturalOrder()));

	}

	/** Cases reported and closed in the period, and open now. */
	record CaseLine(String key, String name, long opened, long closed, long openNow) {

		static final Comparator<CaseLine> MOST_FIRST = Comparator.comparingLong(CaseLine::openNow)
			.thenComparingLong(CaseLine::opened)
			.thenComparingLong(CaseLine::closed)
			.reversed()
			.thenComparing(CaseLine::name, Comparator.nullsLast(Comparator.naturalOrder()));

	}

	/** How long the repairs closed in the period took. */
	record TurnaroundLine(String key, String name, long closed, BigDecimal averageDays, BigDecimal medianDays,
			BigDecimal longestDays) {

		static final Comparator<TurnaroundLine> MOST_FIRST = Comparator.comparingLong(TurnaroundLine::closed)
			.reversed()
			.thenComparing(TurnaroundLine::name, Comparator.nullsLast(Comparator.naturalOrder()));

		static TurnaroundLine of(String key, String name, Days days) {
			return new TurnaroundLine(key, name, days.count(), days.average(), days.median(), days.longest());
		}

	}

	/** Assets, and what those with a purchase cost written down cost together. */
	record AssetLine(String key, String name, long assets, BigDecimal purchaseValue) {

		static final Comparator<AssetLine> MOST_FIRST = Comparator.comparingLong(AssetLine::assets)
			.reversed()
			.thenComparing(AssetLine::name, Comparator.nullsLast(Comparator.naturalOrder()));

	}

	/** Maintenance records, and what those that say a cost came to together. */
	record MaintenanceLine(String key, String name, long records, BigDecimal cost) {

		static final Comparator<MaintenanceLine> MOST_FIRST = Comparator.comparingLong(MaintenanceLine::records)
			.reversed()
			.thenComparing(MaintenanceLine::name, Comparator.nullsLast(Comparator.naturalOrder()));

	}

	/** The key of a department, location or other record: its id, or nothing. */
	static String key(UUID id) {
		return (id != null) ? id.toString() : null;
	}

	/** Looks up what departments or locations are called. An id nothing is known of has no name. */
	static Function<UUID, String> names(Collection<UUID> ids, Function<Collection<UUID>, Map<UUID, UnitRef>> lookup) {
		Map<UUID, UnitRef> found = lookup.apply(ids.stream().filter(Objects::nonNull).collect(Collectors.toSet()));
		return (id) -> {
			UnitRef unit = (id != null) ? found.get(id) : null;
			return (unit != null) ? unit.name() : null;
		};
	}

}
