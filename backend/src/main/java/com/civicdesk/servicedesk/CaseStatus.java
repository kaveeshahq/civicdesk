package com.civicdesk.servicedesk;

/**
 * Every stage a case can be in. A service request uses the first group and an equipment
 * repair the second; both begin as {@link #REPORTED} and end as {@link #CLOSED} or
 * {@link #CANCELLED}. Which moves are allowed is decided elsewhere, per kind of case.
 */
enum CaseStatus {

	REPORTED,

	// Service requests
	IN_PROGRESS,

	WAITING,

	RESOLVED,

	// Equipment repairs
	LETTER_PREPARED,

	AWAITING_TRANSFER,

	DISPATCHED,

	RECEIVED,

	UNDER_INSPECTION,

	AWAITING_APPROVAL,

	REPAIRING,

	RETURNED,

	// The end of either kind
	CLOSED,

	CANCELLED;

	/** Whether nothing more can happen to a case in this status. */
	boolean isFinal() {
		return this == CLOSED || this == CANCELLED;
	}

}
