package com.civicdesk.servicedesk;

/**
 * What can happen to a procurement request that came from a case, as far as the case's
 * timeline cares. None of them moves the case: a draft is nobody's business yet, so the case
 * hears of a request only from the moment it is handed in.
 */
public enum CaseProcurementEvent {

	/** The request was handed in. */
	SUBMITTED(CaseActivityType.PROCUREMENT_SUBMITTED),

	/** The request was sent back to be changed. */
	RETURNED(CaseActivityType.PROCUREMENT_RETURNED),

	/** The request was cancelled after it had been handed in. */
	CANCELLED(CaseActivityType.PROCUREMENT_CANCELLED),

	/** The request was given its final approval. */
	APPROVED(CaseActivityType.PROCUREMENT_APPROVED),

	REJECTED(CaseActivityType.PROCUREMENT_REJECTED),

	/** What the request asks for was ordered from the supplier. */
	ORDERED(CaseActivityType.PROCUREMENT_ORDERED),

	/** What was ordered arrived. */
	RECEIVED(CaseActivityType.PROCUREMENT_RECEIVED);

	private final CaseActivityType activityType;

	CaseProcurementEvent(CaseActivityType activityType) {
		this.activityType = activityType;
	}

	CaseActivityType activityType() {
		return this.activityType;
	}

}
