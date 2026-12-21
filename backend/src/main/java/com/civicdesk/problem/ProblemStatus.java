package com.civicdesk.problem;

import java.util.EnumSet;
import java.util.Set;

/** The stages of a problem. */
enum ProblemStatus {

	/** Written down; nobody has started on it. */
	OPEN("open"),

	/** The cause is being looked for. */
	INVESTIGATING("being investigated"),

	/** The root cause is known. What to do about it is being done. */
	IDENTIFIED("identified"),

	/** Something was done about the cause. Stays open to be reopened if the trouble comes back. */
	RESOLVED("resolved"),

	/** Over and done with. Nothing more can be changed. */
	CLOSED("closed"),

	/** Entered by mistake. Stays on record with the reason. */
	WITHDRAWN("withdrawn");

	private final String inWords;

	ProblemStatus(String inWords) {
		this.inWords = inWords;
	}

	/** The stage as it reads in a sentence: "a problem that is being investigated". */
	String inWords() {
		return this.inWords;
	}

	/**
	 * The stages a problem can be moved to from this one. Withdrawing is not among them: it is
	 * not a step in working on a problem, and has its own request.
	 */
	Set<ProblemStatus> next() {
		return switch (this) {
			case OPEN -> EnumSet.of(INVESTIGATING, IDENTIFIED);
			case INVESTIGATING -> EnumSet.of(IDENTIFIED);
			// What looked like the cause may turn out not to be it.
			case IDENTIFIED -> EnumSet.of(INVESTIGATING, RESOLVED);
			// The trouble may come back although something was done.
			case RESOLVED -> EnumSet.of(IDENTIFIED, CLOSED);
			case CLOSED, WITHDRAWN -> EnumSet.noneOf(ProblemStatus.class);
		};
	}

	/** Whether the problem is still being worked on: not yet resolved, closed or withdrawn. */
	boolean isCurrent() {
		return this == OPEN || this == INVESTIGATING || this == IDENTIFIED;
	}

	/** Whether the root cause is known at this stage. */
	boolean knowsCause() {
		return this == IDENTIFIED || this == RESOLVED || this == CLOSED;
	}

	static Set<ProblemStatus> current() {
		return EnumSet.of(OPEN, INVESTIGATING, IDENTIFIED);
	}

}
