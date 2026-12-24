package com.civicdesk.notification;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.UUID;

/**
 * One daily look at what is waiting in one institution.
 *
 * <p>A {@link ReminderSource} must take the time from here and not from the clock, so that the
 * whole round agrees on what "today" is.
 */
public interface ReminderRound {

	/** The moment the round is held for. */
	Instant now();

	/** The day that moment falls on, where the institution is. */
	LocalDate today();

	/** How long things may wait before somebody is reminded. */
	ReminderSettings settings();

	/**
	 * Reminds each of the given members, unless they were reminded of the same thing about
	 * the same record lately (see {@link ReminderSettings#repeatAfterDays()}). Members who are
	 * not working here right now are left out.
	 * @param recipients memberships of the current institution; {@code null}s are ignored
	 * @throws IllegalArgumentException if the notice is not a reminder
	 */
	void remind(Notice notice, Collection<UUID> recipients);

}
