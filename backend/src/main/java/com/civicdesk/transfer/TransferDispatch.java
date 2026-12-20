package com.civicdesk.transfer;

import java.time.LocalDate;

/**
 * What is written down when an item leaves. People are named in words, because whoever hands
 * an item over or carries it is often not a user of this system.
 *
 * @param dispatchedOn the day it left
 * @param handedOverBy who gave it out
 * @param carriedBy who or what carries it, such as a driver, a vehicle or a courier
 * @param note anything worth recording, such as the condition it left in
 */
record TransferDispatch(LocalDate dispatchedOn, String handedOverBy, String carriedBy, String note) {

	TransferDispatch {
		handedOverBy = TransferDetails.tidy(handedOverBy);
		carriedBy = TransferDetails.tidy(carriedBy);
		note = TransferDetails.tidy(note);
	}

}
