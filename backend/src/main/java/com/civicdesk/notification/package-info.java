/**
 * Notifications and reminders: each member's inbox of what happened to the records they have
 * to do with, and of what has been waiting too long.
 *
 * <p>This module knows nothing of cases, transfers, incidents, problems, procurement requests
 * or assets. Each of those modules decides for itself who has to hear of what, because only
 * it knows who may see its records, and tells them through {@link
 * com.civicdesk.notification.Notifier} at the moment the thing happens, in the same
 * transaction. What is kept here is the message, a pointer to the record, and whether the
 * member has read it.
 *
 * <p>Reminders work the other way round. Once a day this module asks every {@link
 * com.civicdesk.notification.ReminderSource} what is waiting, for each institution in turn,
 * and takes care that nobody is reminded of the same thing every morning.
 *
 * <p>Everything here is owned by one institution, and a notification is shown to the member
 * it is for and to nobody else.
 */
package com.civicdesk.notification;
