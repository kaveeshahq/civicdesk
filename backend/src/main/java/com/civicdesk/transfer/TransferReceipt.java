package com.civicdesk.transfer;

import java.time.LocalDate;

/**
 * What is written down when an item arrives.
 *
 * @param receivedOn the day it arrived
 * @param receivedBy who took it in, by name
 * @param note anything worth recording, such as the condition it arrived in
 */
record TransferReceipt(LocalDate receivedOn, String receivedBy, String note) {

	TransferReceipt {
		receivedBy = TransferDetails.tidy(receivedBy);
		note = TransferDetails.tidy(note);
	}

}
