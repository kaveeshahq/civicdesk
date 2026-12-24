package com.civicdesk.reporting;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import com.civicdesk.shared.error.InvalidRequestException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportPeriodTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);

	@Test
	void withNothingAskedForItIsTheThirtyDaysUpToToday() {
		ReportPeriod period = ReportPeriod.of(null, null, TODAY);

		assertThat(period.from()).isEqualTo(LocalDate.of(2026, 11, 25));
		assertThat(period.to()).isEqualTo(TODAY);
	}

	@Test
	void aPeriodWithOnlyItsFirstDayRunsUntilToday() {
		assertThat(ReportPeriod.of(LocalDate.of(2026, 12, 1), null, TODAY))
			.isEqualTo(new ReportPeriod(LocalDate.of(2026, 12, 1), TODAY));
	}

	@Test
	void aPeriodWithOnlyItsLastDayIsTheThirtyDaysUpToIt() {
		assertThat(ReportPeriod.of(null, LocalDate.of(2026, 6, 30), TODAY))
			.isEqualTo(new ReportPeriod(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)));
	}

	@Test
	void aSingleDayIsAPeriod() {
		assertThat(ReportPeriod.of(TODAY, TODAY, TODAY)).isEqualTo(new ReportPeriod(TODAY, TODAY));
	}

	@Test
	void aPeriodCannotEndBeforeItBegins() {
		assertThatThrownBy(() -> ReportPeriod.of(TODAY, TODAY.minusDays(1), TODAY))
			.isInstanceOfSatisfying(InvalidRequestException.class,
					(refused) -> assertThat(refused.code()).isEqualTo("report.invalid-period"));
		// Also when only the first day is given and it lies ahead.
		assertThatThrownBy(() -> ReportPeriod.of(TODAY.plusDays(1), null, TODAY))
			.isInstanceOfSatisfying(InvalidRequestException.class,
					(refused) -> assertThat(refused.code()).isEqualTo("report.invalid-period"));
	}

	@Test
	void aPeriodCoversAYearAtMost() {
		LocalDate first = LocalDate.of(2026, 1, 1);

		assertThat(ReportPeriod.of(first, first.plusDays(365), TODAY).to()).isEqualTo(LocalDate.of(2027, 1, 1));
		assertThatThrownBy(() -> ReportPeriod.of(first, first.plusDays(366), TODAY))
			.isInstanceOfSatisfying(InvalidRequestException.class,
					(refused) -> assertThat(refused.code()).isEqualTo("report.period-too-long"));
	}

	@Test
	void itsDaysBeginAndEndWhereTheSystemKeepsTime() {
		ReportPeriod period = new ReportPeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 24));
		ZoneId colombo = ZoneId.of("Asia/Colombo");

		// Midnight in Sri Lanka is half past six the evening before in UTC.
		assertThat(period.start(colombo)).isEqualTo(Instant.parse("2026-11-30T18:30:00Z"));
		// The last day counts in full: the period ends as the day after begins.
		assertThat(period.end(colombo)).isEqualTo(Instant.parse("2026-12-24T18:30:00Z"));
	}

}
