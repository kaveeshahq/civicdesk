package com.civicdesk.notification;

/**
 * Something that can say what is waiting. A module that has records which can wait too long
 * offers one of these, and it is asked once a day for each institution.
 *
 * <p>It is called inside a transaction for one institution, so it sees that institution's
 * records and no others. It only has to say what is waiting <em>now</em>: not reminding the
 * same person of the same thing every day is taken care of by the {@link ReminderRound}.
 */
public interface ReminderSource {

	void remind(ReminderRound round);

}
