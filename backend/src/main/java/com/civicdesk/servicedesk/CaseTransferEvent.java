package com.civicdesk.servicedesk;

/**
 * What can happen to an equipment transfer that belongs to a case, as far as the case cares.
 * Two of them say the equipment itself moved, and the case can follow it.
 */
public enum CaseTransferEvent {

	/** The transfer was linked to the case. */
	LINKED(CaseActivityType.TRANSFER_LINKED, null),

	/** The link was taken off again. */
	UNLINKED(CaseActivityType.TRANSFER_UNLINKED, null),

	/** The equipment left. A case that was waiting for exactly that becomes DISPATCHED. */
	DISPATCHED(CaseActivityType.TRANSFER_DISPATCHED, CaseStatus.DISPATCHED),

	/** The equipment arrived. A case whose equipment was on its way becomes RECEIVED. */
	RECEIVED(CaseActivityType.TRANSFER_RECEIVED, CaseStatus.RECEIVED),

	/** What was recorded about the equipment leaving or arriving was corrected. */
	CORRECTED(CaseActivityType.TRANSFER_CORRECTED, null),

	/** The transfer was called off before the equipment left. */
	CANCELLED(CaseActivityType.TRANSFER_CANCELLED, null),

	/** The transfer turned out to have been entered by mistake. */
	WITHDRAWN(CaseActivityType.TRANSFER_WITHDRAWN, null);

	private final CaseActivityType activityType;

	private final CaseStatus stageThatFollows;

	CaseTransferEvent(CaseActivityType activityType, CaseStatus stageThatFollows) {
		this.activityType = activityType;
		this.stageThatFollows = stageThatFollows;
	}

	CaseActivityType activityType() {
		return this.activityType;
	}

	/** The stage a case moves to when this happens, if it is the case's next step anyway. */
	CaseStatus stageThatFollows() {
		return this.stageThatFollows;
	}

}
