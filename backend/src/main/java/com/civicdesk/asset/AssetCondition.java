package com.civicdesk.asset;

/** The state a piece of equipment is in, as judged by whoever looked at it last. */
enum AssetCondition {

	GOOD("Good"),

	/** Works, with wear or small faults. */
	FAIR("Fair"),

	/** Works badly or only in part. */
	POOR("Poor"),

	NOT_WORKING("Not working");

	private final String label;

	AssetCondition(String label) {
		this.label = label;
	}

	/** The condition as people say it. */
	String label() {
		return this.label;
	}

}
