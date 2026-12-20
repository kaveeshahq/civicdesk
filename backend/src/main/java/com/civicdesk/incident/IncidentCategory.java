package com.civicdesk.incident;

/** What kind of service an incident disrupts. The list is the same for every institution. */
enum IncidentCategory {

	NETWORK("Network"),

	INTERNET("Internet"),

	EMAIL("Email"),

	SERVER("Server"),

	SOFTWARE("Software"),

	SECURITY("Security"),

	POWER("Power"),

	OTHER("Other");

	private final String label;

	IncidentCategory(String label) {
		this.label = label;
	}

	String label() {
		return this.label;
	}

}
