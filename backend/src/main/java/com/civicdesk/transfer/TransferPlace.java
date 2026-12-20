package com.civicdesk.transfer;

import java.util.UUID;

import com.civicdesk.shared.error.InvalidRequestException;

/**
 * One end of a transfer: where the item is coming from, or where it is going. It is either
 * one of the institution's own locations or an outside place written in words, such as a
 * repair shop. Never both, and never neither.
 *
 * @param locationId one of the institution's locations
 * @param outsidePlace a place that is not the institution's, in words
 */
record TransferPlace(UUID locationId, String outsidePlace) {

	TransferPlace {
		outsidePlace = (outsidePlace == null || outsidePlace.isBlank()) ? null : outsidePlace.strip();
	}

	static TransferPlace location(UUID locationId) {
		return new TransferPlace(locationId, null);
	}

	static TransferPlace outside(String place) {
		return new TransferPlace(null, place);
	}

	boolean isOutside() {
		return this.locationId == null;
	}

	/** @param whichEnd how to say which end this is: "coming from" or "going to" */
	void requireNamedOneWay(String whichEnd) {
		if ((this.locationId == null) == (this.outsidePlace == null)) {
			throw new InvalidRequestException("transfer.place-invalid", "Say where the item is " + whichEnd
					+ ": either one of the institution's locations, or an outside place in words. Not both.");
		}
	}

}
