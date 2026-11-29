package com.civicdesk.institution;

/** The kind of public body an institution is. Descriptive only; no behaviour depends on it. */
enum InstitutionType {

	MINISTRY,

	DEPARTMENT,

	/** Bureaus, boards, authorities and commissions. */
	STATUTORY_BODY,

	DISTRICT_SECRETARIAT,

	HOSPITAL,

	/** Schools and education offices. */
	EDUCATION,

	OTHER

}
