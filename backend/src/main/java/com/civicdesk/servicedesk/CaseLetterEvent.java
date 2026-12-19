package com.civicdesk.servicedesk;

/** What can happen to a letter that concerns a case, as far as the case's timeline cares. */
public enum CaseLetterEvent {

	/** The letter was linked to the case. */
	LINKED(CaseActivityType.LETTER_LINKED),

	/** The link was taken off again. */
	UNLINKED(CaseActivityType.LETTER_UNLINKED),

	/** A letter linked to the case was sent. */
	SENT(CaseActivityType.LETTER_SENT),

	/** A letter linked to the case turned out to have been entered by mistake. */
	WITHDRAWN(CaseActivityType.LETTER_WITHDRAWN);

	private final CaseActivityType activityType;

	CaseLetterEvent(CaseActivityType activityType) {
		this.activityType = activityType;
	}

	CaseActivityType activityType() {
		return this.activityType;
	}

}
