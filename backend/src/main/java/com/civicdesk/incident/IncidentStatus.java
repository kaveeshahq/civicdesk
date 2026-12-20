package com.civicdesk.incident;

import java.util.EnumSet;
import java.util.Set;

/** The stages of an incident. */
enum IncidentStatus {

	/** Written down; nobody has started on it. */
	OPEN("open"),

	/** Being looked into. Things do not work. */
	INVESTIGATING("being investigated"),

	/** Things work again for now, by a workaround. The cause is still there. */
	MITIGATED("mitigated"),

	/** Put right. Stays open to be reopened if it did not hold. */
	RESOLVED("resolved"),

	/** Over and done with. Nothing more can be changed. */
	CLOSED("closed"),

	/** Entered by mistake. Stays on record with the reason. */
	WITHDRAWN("withdrawn");

	private final String inWords;

	IncidentStatus(String inWords) {
		this.inWords = inWords;
	}

	/** The stage as it reads in a sentence: "an incident that is being investigated". */
	String inWords() {
		return this.inWords;
	}

	/**
	 * The stages an incident can be moved to from this one. Withdrawing is not among them: it
	 * is not a step in handling an incident, and has its own request.
	 */
	Set<IncidentStatus> next() {
		return switch (this) {
			case OPEN -> EnumSet.of(INVESTIGATING, MITIGATED, RESOLVED);
			case INVESTIGATING -> EnumSet.of(MITIGATED, RESOLVED);
			// The workaround may stop working, and a fix may turn out not to hold.
			case MITIGATED -> EnumSet.of(INVESTIGATING, RESOLVED);
			case RESOLVED -> EnumSet.of(INVESTIGATING, CLOSED);
			case CLOSED, WITHDRAWN -> EnumSet.noneOf(IncidentStatus.class);
		};
	}

	/** Whether the disruption is still being dealt with: not yet resolved, closed or withdrawn. */
	boolean isCurrent() {
		return this == OPEN || this == INVESTIGATING || this == MITIGATED;
	}

	/** Whether things worked again when the incident reached this stage. */
	boolean isRestored() {
		return this == MITIGATED || this == RESOLVED || this == CLOSED;
	}

	static Set<IncidentStatus> current() {
		return EnumSet.of(OPEN, INVESTIGATING, MITIGATED);
	}

}
