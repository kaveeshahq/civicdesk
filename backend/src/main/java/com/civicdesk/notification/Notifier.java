package com.civicdesk.notification;

import java.util.Collection;
import java.util.UUID;

/**
 * Tells members that something happened. This is how the other modules reach the inboxes.
 *
 * <p>The caller chooses who is told, and must only choose people who may see the record: this
 * module cannot check that. It is called inside the transaction of the thing that happened, so
 * a notification exists exactly when the thing does.
 */
public interface Notifier {

	/**
	 * Puts the notice in the inbox of each of the given members.
	 *
	 * <p>Whoever did it is left out: nobody needs telling what they did themselves. So is
	 * anyone who is not a working member right now, and anyone named twice is told once.
	 * @param recipients memberships of the current institution; may be empty and may hold
	 * {@code null}s, which are ignored
	 * @param actor the membership of whoever did what the notice tells of
	 * @throws IllegalArgumentException if the notice is a reminder: those are sent through a
	 * {@link ReminderRound}
	 */
	void tell(Notice notice, Collection<UUID> recipients, UUID actor);

}
