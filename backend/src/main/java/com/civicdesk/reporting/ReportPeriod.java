package com.civicdesk.reporting;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

import com.civicdesk.shared.error.InvalidRequestException;

/**
 * The days a report is about, the first and the last both included.
 */
record ReportPeriod(LocalDate from, LocalDate to) {

	/** How many days a report covers when nothing is asked for. */
	static final int USUAL_DAYS = 30;

	/** A report covers a year at most, so that it stays quick to count. */
	static final int LONGEST_DAYS = 366;

	/**
	 * The period asked for. Without a last day it ends today; without a first day it is the
	 * thirty days up to its last.
	 */
	static ReportPeriod of(LocalDate from, LocalDate to, LocalDate today) {
		LocalDate last = (to != null) ? to : today;
		LocalDate first = (from != null) ? from : last.minusDays(USUAL_DAYS - 1);
		if (first.isAfter(last)) {
			throw new InvalidRequestException("report.invalid-period",
					"The period cannot begin (" + first + ") after it ends (" + last + ").");
		}
		if (ChronoUnit.DAYS.between(first, last) >= LONGEST_DAYS) {
			throw new InvalidRequestException("report.period-too-long",
					"A report covers " + LONGEST_DAYS + " days at most. Ask for a shorter period.");
		}
		return new ReportPeriod(first, last);
	}

	/** The first moment of the period where the given time zone is kept. */
	Instant start(ZoneId zone) {
		return this.from.atStartOfDay(zone).toInstant();
	}

	/** The first moment after the period. */
	Instant end(ZoneId zone) {
		return this.to.plusDays(1).atStartOfDay(zone).toInstant();
	}

}
