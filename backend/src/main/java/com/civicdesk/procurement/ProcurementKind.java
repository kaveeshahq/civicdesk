package com.civicdesk.procurement;

/** What kind of thing a request asks to be bought. A fixed list, so requests can be counted. */
enum ProcurementKind {

	EQUIPMENT("Equipment"),

	/** Software, or a licence or subscription for it. */
	SOFTWARE("Software or licence"),

	/** Paying someone outside to repair or service something. */
	REPAIR_SERVICE("Repair service"),

	OTHER("Other");

	private final String label;

	ProcurementKind(String label) {
		this.label = label;
	}

	/** The kind as people read it. */
	String label() {
		return this.label;
	}

}
