package com.civicdesk.asset;

/**
 * What an asset is being used for at the moment, or how its entry ended. This says nothing
 * about the state it is in; that is its {@link AssetCondition}.
 */
enum AssetStatus {

	/** Someone is working with it. */
	IN_USE("In use"),

	/** Kept in a store, waiting to be given out. */
	IN_STORE("In store"),

	/** Out of use while it is being repaired. */
	UNDER_REPAIR("Under repair"),

	/** The institution no longer has it. The entry stays on record and can no longer change. */
	DISPOSED("Disposed"),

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

	/**
	 * Whether the institution still has the asset and its entry stands. Only such a status can
	 * be chosen: disposing of an asset and withdrawing an entry are acts of their own, with
	 * their own reasons.
	 */
	boolean isOpen() {
		return this != DISPOSED && this != WITHDRAWN;
	}

}
