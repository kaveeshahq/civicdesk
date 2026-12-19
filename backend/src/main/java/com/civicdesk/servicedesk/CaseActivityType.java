package com.civicdesk.servicedesk;

/** The kinds of thing that can happen to a case. */
enum CaseActivityType {

	REPORTED,

	DETAILS_CHANGED,

	STATUS_CHANGED,

	ASSIGNED,

	NEXT_ACTION_CHANGED,

	COMMENT,

	/** A letter was linked to the case. Written by the correspondence register. */
	LETTER_LINKED,

	LETTER_UNLINKED,

	LETTER_SENT,

	LETTER_WITHDRAWN

}
