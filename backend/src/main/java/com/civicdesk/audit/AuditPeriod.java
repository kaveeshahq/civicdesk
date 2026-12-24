package com.civicdesk.audit;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import com.civicdesk.shared.error.InvalidRequestException;

/**
 * The days a search of a log is narrowed to. Either end may be left open: a log is read from
 * its newest line backwards, so "everything" is a fair question.
 *
 * @param from the first day, or {@code null} for as far back as the log goes
 * @param to the last day, or {@code null} for up to now
 */
record AuditPeriod(LocalDate from, LocalDate to) {

	AuditPeriod {
		if (from != null && to != null && to.isBefore(from)) {
			throw new InvalidRequestException("audit.invalid-period",
					"The period ends (" + to + ") before it begins (" + from + ").");
		}
	}

	/** The first moment of the first day, or {@code null}. */
	Instant start(ZoneId zone) {
		return (this.from != null) ? this.from.atStartOfDay(zone).toInstant() : null;
	}

	/** The first moment after the last day, or {@code null}. */
	Instant end(ZoneId zone) {
		return (this.to != null) ? this.to.plusDays(1).atStartOfDay(zone).toInstant() : null;
	}

	String words() {
		if (this.from == null && this.to == null) {
			return "all days";
		}
		if (this.from == null) {
			return "up to " + this.to;
		}
		return (this.to == null) ? "from " + this.from : this.from + " to " + this.to;
	}

}
