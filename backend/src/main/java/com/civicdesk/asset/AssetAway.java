package com.civicdesk.asset;

/**
 * Where an asset is while it is not at the location it is kept at.
 *
 * @param place where it is going, or the outside place it is at, in words
 * @param reference the record that says so, such as a transfer number
 */
record AssetAway(State state, String place, String reference) {

	enum State {

		/** The asset has left and has not arrived yet. */
		IN_TRANSIT,

		/** The asset is at a place that is not one of the institution's, such as a repair shop. */
		OUTSIDE

	}

	/** The same in words: "on its way to Head Office with TR-2026-0015". */
	String inWords() {
		return ((this.state == State.IN_TRANSIT) ? "on its way to " : "at ") + this.place + " with " + this.reference;
	}

}
