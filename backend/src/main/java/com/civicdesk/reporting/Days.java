package com.civicdesk.reporting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * How long a number of things took, in days with one decimal. The three figures are empty
 * when there was nothing to measure: no cases took no time, not zero days.
 *
 * @param count how many were measured
 * @param average their mean
 * @param median the middle one: half took less, half took more. Says more than the average
 * when one case dragged on for months
 * @param longest the slowest of them
 */
record Days(long count, BigDecimal average, BigDecimal median, BigDecimal longest) {

	private static final BigDecimal MINUTES_IN_A_DAY = BigDecimal.valueOf(24 * 60);

	static Days of(Collection<Duration> took) {
		if (took.isEmpty()) {
			return new Days(0, null, null, null);
		}
		List<Long> minutes = took.stream().map(Duration::toMinutes).sorted().toList();
		int size = minutes.size();
		long total = minutes.stream().mapToLong(Long::longValue).sum();
		BigDecimal middle = (size % 2 == 1) ? BigDecimal.valueOf(minutes.get(size / 2))
				: BigDecimal.valueOf(minutes.get(size / 2 - 1) + minutes.get(size / 2))
					.divide(BigDecimal.valueOf(2), 4, RoundingMode.HALF_UP);
		return new Days(size,
				days(BigDecimal.valueOf(total).divide(BigDecimal.valueOf(size), 4, RoundingMode.HALF_UP)),
				days(middle), days(BigDecimal.valueOf(minutes.get(size - 1))));
	}

	/** From when a thing began to when it ended. */
	static Duration between(Instant began, Instant ended) {
		return Duration.between(began, ended);
	}

	private static BigDecimal days(BigDecimal minutes) {
		return minutes.divide(MINUTES_IN_A_DAY, 1, RoundingMode.HALF_UP);
	}

}
