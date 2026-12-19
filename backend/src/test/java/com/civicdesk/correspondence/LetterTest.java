package com.civicdesk.correspondence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.civicdesk.shared.error.DomainException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import static com.civicdesk.correspondence.LetterDirection.INCOMING;
import static com.civicdesk.correspondence.LetterDirection.OUTGOING;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What an entry in the correspondence register must contain, and what a correction reports. */
class LetterTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);

	private static final UUID RECORDER = UUID.randomUUID();

	private static LetterDetails incoming() {
		return new LetterDetails("PRC/ADM/2026/45", "Request for a replacement printer", LocalDate.of(2026, 12, 10),
				"Polonnaruwa Rehabilitation Centre", LocalDate.of(2026, 12, 14), DeliveryMethod.POST,
				"Asks Head Office for a replacement.");
	}

	private static LetterDetails outgoing() {
		return new LetterDetails("BOR/IT/2026/118", "Sending a computer to Head Office for inspection",
				LocalDate.of(2026, 11, 19), "Officer in Charge, Polonnaruwa Rehabilitation Centre", null, null, null);
	}

	private static Letter recorded(LetterDirection direction, LetterDetails details) {
		return Letter.record(direction.registerPrefix() + "-2026-0001", direction, details, RECORDER, TODAY);
	}

	private static void assertRefused(ThrowingCallable attempt, String code) {
		assertThatThrownBy(attempt).isInstanceOfSatisfying(DomainException.class,
				(ex) -> assertThat(ex.code()).isEqualTo(code));
	}

	@Test
	void anIncomingLetterStartsAsReceivedAndAnOutgoingOneAsPrepared() {
		Letter received = recorded(INCOMING, incoming());
		Letter prepared = recorded(OUTGOING, outgoing());

		assertThat(received.getStatus()).isEqualTo(LetterStatus.RECEIVED);
		assertThat(received.getReceivedOn()).isEqualTo(LocalDate.of(2026, 12, 14));
		assertThat(received.getDeliveryMethod()).isEqualTo(DeliveryMethod.POST);
		assertThat(received.getRecordedBy()).isEqualTo(RECORDER);
		assertThat(prepared.getStatus()).isEqualTo(LetterStatus.PREPARED);
		assertThat(prepared.getSentOn()).isNull();
		assertThat(prepared.getRegisterNumber()).isEqualTo("OUT-2026-0001");
	}

	@Test
	void textIsTidiedAndEmptyTextCountsAsAbsent() {
		Letter letter = recorded(INCOMING, new LetterDetails("   ", "  Request for toner  ", LocalDate.of(2026, 12, 10),
				" District Secretariat ", LocalDate.of(2026, 12, 12), null, "  "));

		assertThat(letter.getReferenceNumber()).isNull();
		assertThat(letter.getSubject()).isEqualTo("Request for toner");
		assertThat(letter.getCorrespondent()).isEqualTo("District Secretariat");
		assertThat(letter.getSummary()).isNull();
	}

	@Test
	void anOutgoingLetterNeedsItsReferenceButAnIncomingOneMayHaveNone() {
		LetterDetails noReference = new LetterDetails(" ", "Subject", LocalDate.of(2026, 12, 1), "Someone", null, null,
				null);

		assertRefused(() -> recorded(OUTGOING, noReference), "letter.reference-required");
		assertThatCode(() -> recorded(INCOMING, new LetterDetails(null, "Subject", LocalDate.of(2026, 12, 1),
				"Someone", LocalDate.of(2026, 12, 2), null, null)))
			.doesNotThrowAnyException();
	}

	@Test
	void anIncomingLetterNeedsTheDateItArrived() {
		assertRefused(() -> recorded(INCOMING,
				new LetterDetails("X/1", "Subject", LocalDate.of(2026, 12, 1), "Someone", null, null, null)),
				"letter.received-date-required");
	}

	@Test
	void onlyAnIncomingLetterHasAReceivedDateAndAWayItArrived() {
		LetterDetails withReceivedDate = new LetterDetails("BOR/1", "Subject", LocalDate.of(2026, 12, 1), "Someone",
				LocalDate.of(2026, 12, 2), null, null);
		LetterDetails withMethod = new LetterDetails("BOR/1", "Subject", LocalDate.of(2026, 12, 1), "Someone", null,
				DeliveryMethod.POST, null);

		assertRefused(() -> recorded(OUTGOING, withReceivedDate), "letter.incoming-only-detail");
		assertRefused(() -> recorded(OUTGOING, withMethod), "letter.incoming-only-detail");
	}

	@Test
	void anIncomingLetterCannotBeDatedOrReceivedInTheFuture() {
		LocalDate tomorrow = TODAY.plusDays(1);

		assertRefused(() -> recorded(INCOMING, new LetterDetails(null, "Subject", tomorrow, "Someone", TODAY, null, null)),
				"letter.date-in-future");
		assertRefused(() -> recorded(INCOMING, new LetterDetails(null, "Subject", TODAY, "Someone", tomorrow, null, null)),
				"letter.date-in-future");
		assertThatCode(
				() -> recorded(INCOMING, new LetterDetails(null, "Subject", TODAY, "Someone", TODAY, null, null)))
			.doesNotThrowAnyException();
	}

	/** A letter is often drafted a day or two before the date it will carry. */
	@Test
	void anOutgoingLetterBeingPreparedMayBeDatedAhead() {
		Letter letter = recorded(OUTGOING,
				new LetterDetails("BOR/IT/2026/120", "Subject", TODAY.plusDays(2), "Someone", null, null, null));

		assertThat(letter.getLetterDate()).isEqualTo(TODAY.plusDays(2));
	}

	@Test
	void aCorrectionReportsEachDetailThatChangedWithItsOldAndNewValue() {
		Letter letter = recorded(INCOMING, incoming());

		List<String> changes = letter.changeDetails(new LetterDetails("PRC/ADM/2026/54",
				"Request for a replacement printer", LocalDate.of(2026, 12, 9), "Polonnaruwa Centre",
				LocalDate.of(2026, 12, 14), null, "Asks for a replacement and a spare toner."), TODAY);

		assertThat(changes).containsExactly("Reference number: PRC/ADM/2026/45 → PRC/ADM/2026/54",
				"Letter date: 2026-12-10 → 2026-12-09",
				"From: Polonnaruwa Rehabilitation Centre → Polonnaruwa Centre", "Delivery method: POST → (none)",
				"Summary changed");
		assertThat(letter.getReferenceNumber()).isEqualTo("PRC/ADM/2026/54");
		assertThat(letter.getDeliveryMethod()).isNull();
		assertThat(letter.getSummary()).isEqualTo("Asks for a replacement and a spare toner.");
		// What kind of letter it is, and its place in the register, never change.
		assertThat(letter.getDirection()).isEqualTo(INCOMING);
		assertThat(letter.getStatus()).isEqualTo(LetterStatus.RECEIVED);
	}

	@Test
	void whoAnOutgoingLetterIsToIsDescribedAsSuch() {
		Letter letter = recorded(OUTGOING, outgoing());

		List<String> changes = letter.changeDetails(new LetterDetails("BOR/IT/2026/118",
				"Sending a computer to Head Office for inspection", LocalDate.of(2026, 11, 19), "Officer in Charge", null,
				null, null), TODAY);

		assertThat(changes)
			.containsExactly("To: Officer in Charge, Polonnaruwa Rehabilitation Centre → Officer in Charge");
	}

	@Test
	void correctingWithTheSameDetailsChangesNothing() {
		Letter letter = recorded(INCOMING, incoming());

		assertThat(letter.changeDetails(incoming(), TODAY)).isEmpty();
	}

	@Test
	void aCorrectionThatBreaksTheRulesLeavesTheEntryAsItWas() {
		Letter letter = recorded(OUTGOING, outgoing());

		assertRefused(() -> letter.changeDetails(
				new LetterDetails(null, "Changed", LocalDate.of(2026, 11, 20), "Changed", null, null, null), TODAY),
				"letter.reference-required");

		assertThat(letter.getSubject()).isEqualTo("Sending a computer to Head Office for inspection");
		assertThat(letter.getReferenceNumber()).isEqualTo("BOR/IT/2026/118");
	}

	// --- sending ----------------------------------------------------------------------------

	@Test
	void sendingAnOutgoingLetterRecordsHowAndWhenItLeft() {
		Letter letter = recorded(OUTGOING, outgoing());

		letter.send(LocalDate.of(2026, 11, 20), DeliveryMethod.POST, TODAY);

		assertThat(letter.getStatus()).isEqualTo(LetterStatus.SENT);
		assertThat(letter.getSentOn()).isEqualTo(LocalDate.of(2026, 11, 20));
		assertThat(letter.getDeliveryMethod()).isEqualTo(DeliveryMethod.POST);
		assertThat(letter.whereabouts()).isEqualTo("Sent on 2026-11-20");
		assertRefused(() -> letter.send(LocalDate.of(2026, 11, 21), DeliveryMethod.POST, TODAY), "letter.already-sent");
	}

	@Test
	void onlyAnOutgoingLetterIsSent() {
		Letter received = recorded(INCOMING, incoming());

		assertRefused(() -> received.send(TODAY, DeliveryMethod.POST, TODAY), "letter.not-outgoing");
		assertThat(received.getStatus()).isEqualTo(LetterStatus.RECEIVED);
	}

	@Test
	void aLetterCannotLeaveInTheFutureOrBeforeItsOwnDate() {
		Letter letter = recorded(OUTGOING, outgoing());

		assertRefused(() -> letter.send(TODAY.plusDays(1), DeliveryMethod.POST, TODAY), "letter.date-in-future");
		assertRefused(() -> letter.send(LocalDate.of(2026, 11, 18), DeliveryMethod.POST, TODAY),
				"letter.sent-before-dated");
		assertThat(letter.getStatus()).isEqualTo(LetterStatus.PREPARED);
		// The day it is dated, and today, are both fine.
		assertThatCode(() -> letter.send(LocalDate.of(2026, 11, 19), DeliveryMethod.BY_HAND, TODAY))
			.doesNotThrowAnyException();
	}

	@Test
	void howASentLetterLeftCanBeCorrectedAndTheCorrectionIsDescribed() {
		Letter letter = recorded(OUTGOING, outgoing());
		assertRefused(() -> letter.correctDispatch(TODAY, DeliveryMethod.POST, TODAY), "letter.not-sent");
		letter.send(LocalDate.of(2026, 11, 20), DeliveryMethod.POST, TODAY);

		assertThat(letter.correctDispatch(LocalDate.of(2026, 11, 20), DeliveryMethod.POST, TODAY)).isEmpty();
		assertThat(letter.correctDispatch(LocalDate.of(2026, 11, 21), DeliveryMethod.BY_HAND, TODAY))
			.containsExactly("Sent on: 2026-11-20 → 2026-11-21", "Delivery method: POST → BY_HAND");
		assertRefused(() -> letter.correctDispatch(LocalDate.of(2026, 11, 1), DeliveryMethod.POST, TODAY),
				"letter.sent-before-dated");
		assertThat(letter.getSentOn()).isEqualTo(LocalDate.of(2026, 11, 21));
		assertThat(letter.getStatus()).isEqualTo(LetterStatus.SENT);
	}

	@Test
	void aSentLettersDateCannotBeCorrectedToAfterItLeft() {
		Letter letter = recorded(OUTGOING, outgoing());
		letter.send(LocalDate.of(2026, 11, 20), DeliveryMethod.POST, TODAY);

		assertRefused(() -> letter.changeDetails(new LetterDetails("BOR/IT/2026/118", "Subject",
				LocalDate.of(2026, 11, 25), "Someone", null, null, null), TODAY), "letter.sent-before-dated");
		// Correcting other details leaves how it left alone.
		letter.changeDetails(new LetterDetails("BOR/IT/2026/118", "Corrected subject", LocalDate.of(2026, 11, 19),
				"Someone", null, null, null), TODAY);
		assertThat(letter.getDeliveryMethod()).isEqualTo(DeliveryMethod.POST);
		assertThat(letter.getSentOn()).isEqualTo(LocalDate.of(2026, 11, 20));
	}

	// --- withdrawing ------------------------------------------------------------------------

	@Test
	void aWithdrawnEntryKeepsItsReasonAndCanNoLongerBeTouched() {
		Letter letter = recorded(OUTGOING, outgoing());
		letter.send(LocalDate.of(2026, 11, 20), DeliveryMethod.POST, TODAY);

		letter.withdraw("  Entered twice; see OUT-2026-0004  ");

		assertThat(letter.getStatus()).isEqualTo(LetterStatus.WITHDRAWN);
		assertThat(letter.getWithdrawnReason()).isEqualTo("Entered twice; see OUT-2026-0004");
		// What was recorded before stays as it was.
		assertThat(letter.getSentOn()).isEqualTo(LocalDate.of(2026, 11, 20));
		assertRefused(() -> letter.changeDetails(outgoing(), TODAY), "letter.withdrawn");
		assertRefused(() -> letter.send(TODAY, DeliveryMethod.POST, TODAY), "letter.withdrawn");
		assertRefused(() -> letter.withdraw("Again"), "letter.withdrawn");
		assertRefused(letter::requireNotWithdrawn, "letter.withdrawn");
	}

	@Test
	void anIncomingLetterCanBeWithdrawnToo() {
		Letter letter = recorded(INCOMING, incoming());

		letter.withdraw("Belongs to another office");

		assertThat(letter.getStatus()).isEqualTo(LetterStatus.WITHDRAWN);
		assertThatThrownBy(() -> recorded(INCOMING, incoming()).withdraw("  "))
			.isInstanceOf(IllegalArgumentException.class);
	}

	// --- how a letter is described elsewhere ------------------------------------------------

	@Test
	void aLetterIsDescribedByItsNumbersAndSubject() {
		Letter prepared = recorded(OUTGOING, outgoing());
		Letter withoutReference = recorded(INCOMING, new LetterDetails(null, "Quotation for toner",
				LocalDate.of(2026, 12, 1), "A supplier", LocalDate.of(2026, 12, 3), null, null));

		assertThat(prepared.described())
			.isEqualTo("OUT-2026-0001 (BOR/IT/2026/118): Sending a computer to Head Office for inspection");
		assertThat(prepared.whereabouts()).isEqualTo("Being prepared");
		assertThat(withoutReference.described()).isEqualTo("IN-2026-0001: Quotation for toner");
		assertThat(withoutReference.whereabouts()).isEqualTo("Received on 2026-12-03");
	}

	@Test
	void registerNumbersLookLikeThoseOfAPaperRegister() {
		assertThat(RegisterNumbers.format(INCOMING, 2026, 7)).isEqualTo("IN-2026-0007");
		assertThat(RegisterNumbers.format(OUTGOING, 2026, 12)).isEqualTo("OUT-2026-0012");
		// A busy register simply grows another digit.
		assertThat(RegisterNumbers.format(OUTGOING, 2027, 12345)).isEqualTo("OUT-2027-12345");
	}

}
