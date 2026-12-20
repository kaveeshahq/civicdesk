package com.civicdesk.transfer;

import java.util.UUID;

/**
 * What is written down when a transfer is asked for. Text is tidied on the way in: surrounding
 * spaces are dropped and empty text counts as absent.
 *
 * @param itemDescription the piece of equipment, in words
 * @param itemIdentifier its serial or inventory number
 * @param accessories what travels with it, such as cables or its box
 * @param reason why it is being moved
 * @param from where it is now
 * @param to where it is to go
 * @param assetId the asset in the register that is being moved, or {@code null} for an item
 * that is only described in words
 */
record TransferDetails(String itemDescription, String itemIdentifier, String accessories, String reason,
		TransferPlace from, TransferPlace to, UUID assetId) {

	TransferDetails {
		itemDescription = tidy(itemDescription);
		itemIdentifier = tidy(itemIdentifier);
		accessories = tidy(accessories);
		reason = tidy(reason);
	}

	/** A transfer of an item that is only described in words. */
	TransferDetails(String itemDescription, String itemIdentifier, String accessories, String reason,
			TransferPlace from, TransferPlace to) {
		this(itemDescription, itemIdentifier, accessories, reason, from, to, null);
	}

	/** The same details, about the given item. */
	TransferDetails about(String itemDescription, String itemIdentifier, UUID assetId) {
		return new TransferDetails(itemDescription, itemIdentifier, this.accessories, this.reason, this.from, this.to,
				assetId);
	}

	static String tidy(String text) {
		return (text == null || text.isBlank()) ? null : text.strip();
	}

}
