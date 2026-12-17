package com.civicdesk.correspondence;

import java.time.LocalDate;

/**
 * What is written down about a letter. Text is tidied on the way in: surrounding spaces are
 * dropped and empty text counts as absent.
 *
 * @param referenceNumber the official reference written on the letter, such as
 * {@code BOR/IT/2026/118}
 * @param letterDate the date written on the letter
 * @param correspondent who the letter is from (incoming) or to (outgoing)
 * @param receivedOn the day an incoming letter arrived
 * @param deliveryMethod how an incoming letter arrived
 * @param summary briefly, what the letter says or asks for
 */
record LetterDetails(String referenceNumber, String subject, LocalDate letterDate, String correspondent,
		LocalDate receivedOn, DeliveryMethod deliveryMethod, String summary) {

	LetterDetails {
		referenceNumber = tidy(referenceNumber);
		subject = tidy(subject);
		correspondent = tidy(correspondent);
		summary = tidy(summary);
	}

	private static String tidy(String text) {
		return (text == null || text.isBlank()) ? null : text.strip();
	}

}
