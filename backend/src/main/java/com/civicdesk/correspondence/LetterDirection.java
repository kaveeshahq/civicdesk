package com.civicdesk.correspondence;

/** Whether the institution received a letter or wrote it. */
enum LetterDirection {

	/** Received by the institution. */
	INCOMING("IN"),

	/** Written by the institution. */
	OUTGOING("OUT");

	private final String registerPrefix;

	LetterDirection(String registerPrefix) {
		this.registerPrefix = registerPrefix;
	}

	/** What register numbers for this direction start with. */
	String registerPrefix() {
		return this.registerPrefix;
	}

}
