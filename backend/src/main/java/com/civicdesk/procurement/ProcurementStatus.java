package com.civicdesk.procurement;

import java.util.EnumSet;
import java.util.Set;

/** The stages of a procurement request. */
enum ProcurementStatus {

	/** Being written. Its writer changes it freely; nobody has been asked for anything yet. */
	DRAFT("a draft"),

	/** Handed in. What it asks for is fixed; quotations can still be added. */
	SUBMITTED("submitted"),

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
			// A submitted request that needs changing goes back to being a draft.
			case SUBMITTED -> EnumSet.of(DRAFT, CANCELLED);
			case CANCELLED -> EnumSet.noneOf(ProcurementStatus.class);
		};
	}

}
