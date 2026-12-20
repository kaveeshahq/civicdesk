package com.civicdesk.asset;

/** How an asset left the institution for good. */
enum DisposalMethod {

	/** Written off as beyond use, usually on the report of a board of survey. */
	CONDEMNED("Condemned"),

	/** Sold, by auction or otherwise. */
	SOLD("Sold"),

	DONATED("Donated"),

	/** Handed over to another institution for good. */
	TRANSFERRED_OUT("Transferred to another institution"),

	/** Lost or stolen, and written off. */
	LOST("Lost or stolen"),

	OTHER("Disposed of");

	private final String label;

	DisposalMethod(String label) {
		this.label = label;
	}

	/** The method as people say it. */
	String label() {
		return this.label;
	}

}
