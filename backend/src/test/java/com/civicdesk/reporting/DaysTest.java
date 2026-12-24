package com.civicdesk.reporting;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.civicdesk.reporting.CaseReportService.OpenByAge;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DaysTest {

	@Test
	void nothingMeasuredHasNoAverageRatherThanZeroDays() {
		Days none = Days.of(List.of());

		assertThat(none.count()).isZero();
		assertThat(none.average()).isNull();
		assertThat(none.median()).isNull();
		assertThat(none.longest()).isNull();
	}

	@Test
	void oneThingIsItsOwnAverageMedianAndLongest() {
		Days one = Days.of(List.of(Duration.ofHours(36)));

		assertThat(one.count()).isEqualTo(1);
		assertThat(one.average()).isEqualByComparingTo("1.5");
		assertThat(one.median()).isEqualByComparingTo("1.5");
		assertThat(one.longest()).isEqualByComparingTo("1.5");
	}

	@Test
	void theMedianIsTheMiddleOneAndIsNotPulledUpByOneThatDraggedOn() {
		Days days = Days.of(List.of(Duration.ofDays(2), Duration.ofDays(90), Duration.ofDays(1)));

		assertThat(days.count()).isEqualTo(3);
		assertThat(days.average()).isEqualByComparingTo("31.0");
		assertThat(days.median()).isEqualByComparingTo("2.0");
		assertThat(days.longest()).isEqualByComparingTo("90.0");
	}

	@Test
	void withAnEvenNumberTheMedianLiesBetweenTheTwoInTheMiddle() {
		Days days = Days.of(List.of(Duration.ofDays(1), Duration.ofDays(2), Duration.ofDays(5), Duration.ofDays(40)));

		assertThat(days.median()).isEqualByComparingTo("3.5");
	}

	@Test
	void daysAreGivenToOneDecimal() {
		// 8 hours is a third of a day; 20 hours is five sixths.
		Days days = Days.of(List.of(Duration.ofHours(8), Duration.ofHours(20)));

		assertThat(days.average()).isEqualTo(new BigDecimal("0.6"));
		assertThat(days.longest()).isEqualTo(new BigDecimal("0.8"));
		assertThat(Days.of(List.of(Duration.ofMinutes(5))).average()).isEqualTo(new BigDecimal("0.0"));
	}

	@Test
	void openCasesAreSortedByHowLongAgoTheyWereReported() {
		Instant now = Instant.parse("2026-12-24T06:00:00Z");

		OpenByAge ages = CaseReportService.ages(List.of(now.minus(Duration.ofHours(1)),
				now.minus(Duration.ofDays(6).plusHours(23)), now.minus(Duration.ofDays(7)),
				now.minus(Duration.ofDays(30).plusHours(5)), now.minus(Duration.ofDays(31)),
				now.minus(Duration.ofDays(400))), now);

		assertThat(ages.underSevenDays()).isEqualTo(2);
		assertThat(ages.sevenToThirtyDays()).isEqualTo(2);
		assertThat(ages.overThirtyDays()).isEqualTo(2);
	}

}
