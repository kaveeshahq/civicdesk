package com.civicdesk.asset;

import java.util.UUID;

/**
 * One journey of a piece of equipment, as reported by whoever records such journeys.
 *
 * @param reference what people quote for the journey, such as a transfer number
 * @param from where it set off from, in words
 * @param toLocationId the institution's location it is going to; {@code null} when it is
 * going to a place outside the institution
 * @param to where it is going, in words
 */
public record AssetJourney(String reference, String from, UUID toLocationId, String to) {

	public AssetJourney {
		if (reference == null || reference.isBlank() || from == null || from.isBlank() || to == null || to.isBlank()) {
			throw new IllegalArgumentException("A journey needs its reference and both of its ends.");
		}
	}

}
