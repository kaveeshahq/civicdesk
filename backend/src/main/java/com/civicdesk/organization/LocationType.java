package com.civicdesk.organization;

/** What kind of place a location is. Descriptive only; no behaviour depends on it. */
enum LocationType {

	HEAD_OFFICE,

	DISTRICT_OFFICE,

	/** An operational site, such as a rehabilitation centre. */
	CENTRE,

	OTHER

}
