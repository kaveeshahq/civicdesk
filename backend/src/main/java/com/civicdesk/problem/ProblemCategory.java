package com.civicdesk.problem;

/** What kind of thing a problem is about. The list is the same for every institution. */
enum ProblemCategory {

	HARDWARE("Hardware"),

	NETWORK("Network"),

	INTERNET("Internet"),

	EMAIL("Email"),

	SERVER("Server"),

	SOFTWARE("Software"),

	SECURITY("Security"),

	POWER("Power"),

	OTHER("Other");

	private final String label;

	ProblemCategory(String label) {
		this.label = label;
	}

	String label() {
		return this.label;
	}

}
