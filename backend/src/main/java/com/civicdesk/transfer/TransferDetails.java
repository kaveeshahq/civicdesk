package com.civicdesk.transfer;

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
 */
record TransferDetails(String itemDescription, String itemIdentifier, String accessories, String reason,
		TransferPlace from, TransferPlace to) {

	TransferDetails {
		itemDescription = tidy(itemDescription);
		itemIdentifier = tidy(itemIdentifier);
		accessories = tidy(accessories);
		reason = tidy(reason);
	}

	private static String tidy(String text) {
		return (text == null || text.isBlank()) ? null : text.strip();
	}

}
