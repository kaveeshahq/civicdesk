package com.civicdesk.transfer;

import java.time.LocalDate;

/**
 * What is written down when an item arrives.
 *
 * @param receivedOn the day it arrived
 * @param receivedBy who took it in, by name
 * @param handedBackTo who the item was given back to, by name; only for an item that has come
 * back from where it was sent, and may be filled in later
 * @param note anything worth recording, such as the condition it arrived in
 */
record TransferReceipt(LocalDate receivedOn, String receivedBy, String handedBackTo, String note) {

	TransferReceipt {
		receivedBy = TransferDetails.tidy(receivedBy);
		handedBackTo = TransferDetails.tidy(handedBackTo);
		note = TransferDetails.tidy(note);
	}

}
