package com.civicdesk.incident;

/** The kinds of thing that can happen to an incident. */
enum IncidentActivityType {

	RECORDED,

	DETAILS_CHANGED,

	STATUS_CHANGED,

	/** Someone else became responsible for it. */
	ASSIGNED,

	/** A progress update written by IT staff. */
	UPDATE,

	/** A case was made part of the incident. */
	CASE_LINKED,

	CASE_UNLINKED,

	/** The incident turned out to have been entered by mistake. */
	WITHDRAWN

}
