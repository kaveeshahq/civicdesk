package com.civicdesk.servicedesk;

/**
 * What can happen to an incident a case is part of, as far as the case's timeline cares. None
 * of them moves the case: whether a person's own trouble is over is for IT staff to say.
 */
public enum CaseIncidentEvent {

	/** The case was made part of the incident. */
	LINKED(CaseActivityType.INCIDENT_LINKED),

	/** The case was taken off the incident again. */
	UNLINKED(CaseActivityType.INCIDENT_UNLINKED),

	/** Things work again for now, by a workaround. */
	MITIGATED(CaseActivityType.INCIDENT_MITIGATED),

	/** The incident was resolved. */
	RESOLVED(CaseActivityType.INCIDENT_RESOLVED),

	/** The incident is being looked into again after it seemed to be over. */
	REOPENED(CaseActivityType.INCIDENT_REOPENED),

	/** The incident turned out to have been entered by mistake. */
	WITHDRAWN(CaseActivityType.INCIDENT_WITHDRAWN);

	private final CaseActivityType activityType;

	CaseIncidentEvent(CaseActivityType activityType) {
		this.activityType = activityType;
	}

	CaseActivityType activityType() {
		return this.activityType;
	}

}
