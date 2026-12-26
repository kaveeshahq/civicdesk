package com.civicdesk.procurement;

import java.util.EnumSet;
import java.util.Set;

/** The stages of a procurement request. */
enum ProcurementStatus {

	/** Being written. Its writer changes it freely; nobody has been asked for anything yet. */
	DRAFT("a draft"),

	/** Handed in, and waiting for the department it is for. Quotations can still be added. */
	SUBMITTED("submitted"),

	/** The department it is for agreed. Waiting for the institution's final approval. */
	DEPARTMENT_APPROVED("approved by its department"),

	/** Finally approved, on one quotation. Its quotations are fixed from here on. */
	APPROVED("approved"),

	/** Ordered from the supplier. */
	ORDERED("ordered"),

	/** What was ordered arrived. What is equipment can now be entered in the asset register. */
	RECEIVED("received"),

	/** Finished. Stays on record as it is. */
	CLOSED("closed"),

	/** Refused by one of those who decide. Stays on record with the reason. */
	REJECTED("rejected"),

	/** Given up. Stays on record with the reason. */
	CANCELLED("cancelled");

	private final String inWords;

	ProcurementStatus(String inWords) {
		this.inWords = inWords;
	}

	/** The stage as it reads in a sentence: "a request that is submitted". */
	String inWords() {
		return this.inWords;
	}

	/** The stages a request can be moved to from this one. */
	Set<ProcurementStatus> next() {
		return switch (this) {
			case DRAFT -> EnumSet.of(SUBMITTED, CANCELLED);
			// A request that needs changing goes back to being a draft, and is decided afresh.
			case SUBMITTED -> EnumSet.of(DEPARTMENT_APPROVED, DRAFT, REJECTED, CANCELLED);
			case DEPARTMENT_APPROVED -> EnumSet.of(APPROVED, DRAFT, REJECTED, CANCELLED);
			case APPROVED -> EnumSet.of(ORDERED, CANCELLED);
			case ORDERED -> EnumSet.of(RECEIVED, CANCELLED);
			// What has arrived cannot be given up any more.
			case RECEIVED -> EnumSet.of(CLOSED);
			case CLOSED, REJECTED, CANCELLED -> EnumSet.noneOf(ProcurementStatus.class);
		};
	}

	/** The stages in which there is still something to do: every stage that is not final. */
	static Set<ProcurementStatus> open() {
		Set<ProcurementStatus> open = EnumSet.allOf(ProcurementStatus.class);
		open.removeIf(ProcurementStatus::isFinal);
		return open;
	}

	/** The stages in which a request waits for somebody to approve or reject it. */
	static Set<ProcurementStatus> awaitingDecision() {
		return EnumSet.of(SUBMITTED, DEPARTMENT_APPROVED);
	}

	/** Whether the request is waiting for somebody to approve or reject it. */
	boolean awaitsDecision() {
		return awaitingDecision().contains(this);
	}

	/** Whether the request has its final approval, whatever became of it since. */
	boolean isApproved() {
		return this == APPROVED || this == ORDERED || this == RECEIVED || this == CLOSED;
	}

	/** Whether nothing more can be done to the request. */
	boolean isFinal() {
		return next().isEmpty();
	}

}
