package com.civicdesk.notification;

/**
 * What a notification tells its reader. The first group says that something happened; the
 * reminders say that something has not.
 */
public enum NotificationKind {

	/** A new case came in. */
	CASE_REPORTED(false),

	/** A case was given to the reader. */
	CASE_ASSIGNED(false),

	/** A case the reader reported or works on moved to another stage. */
	CASE_STATUS_CHANGED(false),

	/** Somebody commented on a case the reader reported or works on. */
	CASE_COMMENTED(false),

	/** A case waits for an approval the reader can give. */
	CASE_APPROVAL_NEEDED(false),

	/** Nothing has happened on an open case for some time. */
	CASE_STALE(true),

	/** The item of a transfer left. */
	TRANSFER_DISPATCHED(false),

	/** The item of a transfer arrived. */
	TRANSFER_RECEIVED(false),

	/** An item left some time ago and nobody has said that it arrived. */
	TRANSFER_NOT_RECEIVED(true),

	/** A disruption those in charge must know of began, or was marked as one. */
	MAJOR_INCIDENT_DECLARED(false),

	/** Such a disruption is over. */
	MAJOR_INCIDENT_RESOLVED(false),

	/** The reader was given something to do about a problem. */
	ACTION_ASSIGNED(false),

	/** Something the reader is to do is due tomorrow. */
	ACTION_DUE_SOON(true),

	/** Something the reader is to do should have been done by now. */
	ACTION_OVERDUE(true),

	/** A procurement request was handed in and the reader is to decide it. */
	PROCUREMENT_SUBMITTED(false),

	/** A department approved a procurement request; the final approval is the reader's. */
	PROCUREMENT_DEPARTMENT_APPROVED(false),

	/** The reader's procurement request has its final approval. */
	PROCUREMENT_APPROVED(false),

	/** The reader's procurement request was rejected. */
	PROCUREMENT_REJECTED(false),

	/** The reader's procurement request was sent back to be changed. */
	PROCUREMENT_RETURNED(false),

	/** What the reader asked for has arrived. */
	PROCUREMENT_RECEIVED(false),

	/** A procurement request has been waiting for the reader's decision. */
	PROCUREMENT_DECISION_WAITING(true),

	/** An order should have arrived by now. */
	PROCUREMENT_ORDER_OVERDUE(true),

	/** The warranty of an asset is about to end. */
	WARRANTY_ENDING(true);

	private final boolean reminder;

	NotificationKind(boolean reminder) {
		this.reminder = reminder;
	}

	/** Whether it says that something is waiting, not that something happened. */
	public boolean isReminder() {
		return this.reminder;
	}

}
