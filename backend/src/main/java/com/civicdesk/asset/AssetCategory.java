package com.civicdesk.asset;

/**
 * What kind of equipment an asset is. The list is the same for every institution; anything it
 * does not name is {@link #OTHER}, and the description says what it is.
 */
public enum AssetCategory {

	DESKTOP("Desktop computer"),

	LAPTOP("Laptop"),

	MONITOR("Monitor"),

	PRINTER("Printer"),

	SCANNER("Scanner"),

	UPS("UPS"),

	NETWORK_DEVICE("Network device"),

	SERVER("Server"),

	PROJECTOR("Projector"),

	OTHER("Other");

	private final String label;

	AssetCategory(String label) {
		this.label = label;
	}

	/** The category as people say it. */
	String label() {
		return this.label;
	}

}
