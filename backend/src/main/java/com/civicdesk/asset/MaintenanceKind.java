package com.civicdesk.asset;

/** The kinds of work done on an asset. */
enum MaintenanceKind {

	/** Something broken was put right. */
	REPAIR("Repair"),

	/** Routine upkeep, such as cleaning or replacing worn parts. */
	SERVICE("Service"),

	/** The asset was made better than it was: more memory, a new disk. */
	UPGRADE("Upgrade"),

	/** The asset was looked at and its state written down, without changing it. */
	INSPECTION("Inspection");

	private final String label;

	MaintenanceKind(String label) {
		this.label = label;
	}

	String label() {
		return this.label;
	}

}
