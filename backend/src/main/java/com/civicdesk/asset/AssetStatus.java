package com.civicdesk.asset;

/**
 * What an asset is being used for at the moment. This says nothing about the state it is in;
 * that is its {@link AssetCondition}.
 */
enum AssetStatus {

	/** Someone is working with it. */
	IN_USE("In use"),

	/** Kept in a store, waiting to be given out. */
	IN_STORE("In store"),

	/** Out of use while it is being repaired. */
	UNDER_REPAIR("Under repair"),

	/** The entry was made by mistake. It stays on record and can no longer change. */
	WITHDRAWN("Withdrawn");

	private final String label;

	AssetStatus(String label) {
		this.label = label;
	}

	/** The status as people say it. */
	String label() {
		return this.label;
	}

	/** Whether a new entry may start out like this. Nothing is registered as a mistake. */
	boolean canBeRegisteredAs() {
		return this != WITHDRAWN;
	}

}
