package com.civicdesk.incident;

/** How badly an incident disrupts work, from least to most. */
enum IncidentSeverity {

	LOW("Low"),

	MEDIUM("Medium"),

	HIGH("High"),

	CRITICAL("Critical");

	private final String label;

	IncidentSeverity(String label) {
		this.label = label;
	}

	String label() {
		return this.label;
	}

}
