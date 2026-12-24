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

	LETTER_WITHDRAWN,

	/** An equipment transfer was linked to the case. Written by the transfers module. */
	TRANSFER_LINKED,

	TRANSFER_UNLINKED,

	TRANSFER_DISPATCHED,

	TRANSFER_RECEIVED,

	/** What was recorded about a transfer leaving or arriving was corrected. */
	TRANSFER_CORRECTED,

	TRANSFER_CANCELLED,

	TRANSFER_WITHDRAWN,

	/** The case was made part of an incident. Written by the incidents module. */
	INCIDENT_LINKED,

	INCIDENT_UNLINKED,

	INCIDENT_MITIGATED,

	INCIDENT_RESOLVED,

	INCIDENT_REOPENED,

	INCIDENT_WITHDRAWN,

	/** A procurement request that came from the case was handed in. Written by the procurement module. */
	PROCUREMENT_SUBMITTED,

	PROCUREMENT_RETURNED,

	PROCUREMENT_CANCELLED,

	PROCUREMENT_APPROVED,

	PROCUREMENT_REJECTED,

	PROCUREMENT_ORDERED,

	PROCUREMENT_RECEIVED

}
