package com.civicdesk.problem;

/** The kinds of thing that can happen to a problem. */
enum ProblemActivityType {

	RECORDED,

	DETAILS_CHANGED,

	STATUS_CHANGED,

	/** Someone else was made responsible for it. */
	ASSIGNED,

	/** A note on how the work is going. */
	UPDATE,

	INCIDENT_LINKED,

	INCIDENT_UNLINKED,

	CASE_LINKED,

	CASE_UNLINKED,

	/** A corrective action was asked for. */
	ACTION_ADDED,

	/** What an action asks for, who is to do it or by when was changed. */
	ACTION_CHANGED,

	ACTION_DONE,

	/** An action was given up, with the reason. */
	ACTION_DROPPED,

	WITHDRAWN

}
