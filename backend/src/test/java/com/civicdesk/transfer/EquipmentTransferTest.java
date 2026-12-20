package com.civicdesk.transfer;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import com.civicdesk.shared.error.DomainException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What a transfer must say, which journeys make sense, and what a correction reports. */
class EquipmentTransferTest {

	private static final UUID REQUESTER = UUID.randomUUID();

	private static final UUID POLONNARUWA = UUID.randomUUID();

	private static final UUID HEAD_OFFICE = UUID.randomUUID();

	private static final UUID KANDY = UUID.randomUUID();

	private static final Map<UUID, String> NAMES = Map.of(POLONNARUWA, "Polonnaruwa Rehabilitation Centre",
			HEAD_OFFICE, "Head Office", KANDY, "Kandy District Office");

	private static final Function<TransferPlace, String> PLACE_NAMES = (place) -> place.isOutside()
			? place.outsidePlace() : NAMES.get(place.locationId());

	private static TransferDetails details(TransferPlace from, TransferPlace to) {
		return new TransferDetails("Desktop computer, Dell OptiPlex 3080", "BOR/INV/2021/0456",
				"Power cable and keyboard", "For inspection at Head Office, as asked in letter BOR/IT/2026/118.", from,
				to);
	}

	private static TransferDetails toHeadOffice() {
		return details(TransferPlace.location(POLONNARUWA), TransferPlace.location(HEAD_OFFICE));
	}

	private static EquipmentTransfer requested(TransferDetails details) {
		return EquipmentTransfer.request("TR-2026-0001", details, REQUESTER);
	}

	private static void assertRefused(ThrowingCallable attempt, String code) {
		assertThatThrownBy(attempt).isInstanceOfSatisfying(DomainException.class,
				(ex) -> assertThat(ex.code()).isEqualTo(code));
	}

	@Test
	void aTransferStartsAsRequestedWithEverythingThatWasWrittenDown() {
		EquipmentTransfer transfer = requested(toHeadOffice());

		assertThat(transfer.getTransferNumber()).isEqualTo("TR-2026-0001");
		assertThat(transfer.getStatus()).isEqualTo(TransferStatus.REQUESTED);
		assertThat(transfer.getItemDescription()).isEqualTo("Desktop computer, Dell OptiPlex 3080");
		assertThat(transfer.getItemIdentifier()).isEqualTo("BOR/INV/2021/0456");
		assertThat(transfer.getAccessories()).isEqualTo("Power cable and keyboard");
		assertThat(transfer.getReason()).startsWith("For inspection at Head Office");
		assertThat(transfer.getFrom()).isEqualTo(TransferPlace.location(POLONNARUWA));
		assertThat(transfer.getTo()).isEqualTo(TransferPlace.location(HEAD_OFFICE));
		assertThat(transfer.getRequestedBy()).isEqualTo(REQUESTER);
		assertThat(transfer.described())
			.isEqualTo("TR-2026-0001: Desktop computer, Dell OptiPlex 3080 (BOR/INV/2021/0456)");
	}

	@Test
	void textIsTidiedAndEmptyTextCountsAsAbsent() {
		EquipmentTransfer transfer = requested(new TransferDetails("  Laser printer  ", "   ", "", "  Toner leak.  ",
				TransferPlace.location(POLONNARUWA), TransferPlace.outside("  ABC Computers, Colombo 03  ")));

		assertThat(transfer.getItemDescription()).isEqualTo("Laser printer");
		assertThat(transfer.getItemIdentifier()).isNull();
		assertThat(transfer.getAccessories()).isNull();
		assertThat(transfer.getReason()).isEqualTo("Toner leak.");
		assertThat(transfer.getTo().outsidePlace()).isEqualTo("ABC Computers, Colombo 03");
		assertThat(transfer.described()).isEqualTo("TR-2026-0001: Laser printer");
	}

	@Test
	void anEndOfTheJourneyMayBeAnOutsidePlace() {
		EquipmentTransfer toTheShop = requested(
				details(TransferPlace.location(HEAD_OFFICE), TransferPlace.outside("ABC Computers, Colombo 03")));
		EquipmentTransfer fromTheShop = requested(
				details(TransferPlace.outside("ABC Computers, Colombo 03"), TransferPlace.location(HEAD_OFFICE)));

		assertThat(toTheShop.getTo().isOutside()).isTrue();
		assertThat(toTheShop.getFrom().isOutside()).isFalse();
		assertThat(fromTheShop.getFrom().isOutside()).isTrue();
		assertThat(fromTheShop.getTo().locationId()).isEqualTo(HEAD_OFFICE);
	}

	@Test
	void eachEndIsNamedExactlyOneWay() {
		TransferPlace headOffice = TransferPlace.location(HEAD_OFFICE);
		TransferPlace nowhere = new TransferPlace(null, null);
		TransferPlace blank = new TransferPlace(null, "   ");
		TransferPlace both = new TransferPlace(POLONNARUWA, "Polonnaruwa");

		assertRefused(() -> requested(details(nowhere, headOffice)), "transfer.place-invalid");
		assertRefused(() -> requested(details(blank, headOffice)), "transfer.place-invalid");
		assertRefused(() -> requested(details(both, headOffice)), "transfer.place-invalid");
		assertRefused(() -> requested(details(headOffice, nowhere)), "transfer.place-invalid");
		assertRefused(() -> requested(details(headOffice, both)), "transfer.place-invalid");
		assertThatThrownBy(() -> requested(details(nowhere, headOffice))).hasMessageContaining("coming from");
		assertThatThrownBy(() -> requested(details(headOffice, nowhere))).hasMessageContaining("going to");
	}

	@Test
	void aJourneyHasAtLeastOneEndInsideTheInstitutionAndTwoDifferentEnds() {
		assertRefused(() -> requested(details(TransferPlace.outside("Shop A"), TransferPlace.outside("Shop B"))),
				"transfer.both-outside");
		assertRefused(() -> requested(details(TransferPlace.outside("Shop A"), TransferPlace.outside("Shop A"))),
				"transfer.both-outside");
		assertRefused(() -> requested(details(TransferPlace.location(KANDY), TransferPlace.location(KANDY))),
				"transfer.same-place");
	}

	@Test
	void aCorrectionReportsEachChangedDetailWithItsOldAndNewValue() {
		EquipmentTransfer transfer = requested(toHeadOffice());

		List<String> changes = transfer.changeDetails(
				new TransferDetails("Desktop computer, Dell OptiPlex 3090", null, "Power cable", "Changed reason.",
						TransferPlace.location(KANDY), TransferPlace.outside("ABC Computers, Colombo 03")),
				PLACE_NAMES);

		assertThat(changes).containsExactly(
				"Item: Desktop computer, Dell OptiPlex 3080 → Desktop computer, Dell OptiPlex 3090",
				"Serial or inventory number: BOR/INV/2021/0456 → (none)",
				"Accessories: Power cable and keyboard → Power cable", "Reason changed",
				"From: Polonnaruwa Rehabilitation Centre → Kandy District Office",
				"To: Head Office → ABC Computers, Colombo 03");
		assertThat(transfer.getItemDescription()).isEqualTo("Desktop computer, Dell OptiPlex 3090");
		assertThat(transfer.getItemIdentifier()).isNull();
		assertThat(transfer.getFrom()).isEqualTo(TransferPlace.location(KANDY));
		assertThat(transfer.getTo()).isEqualTo(TransferPlace.outside("ABC Computers, Colombo 03"));
		assertThat(transfer.getStatus()).isEqualTo(TransferStatus.REQUESTED);
		assertThat(transfer.getTransferNumber()).isEqualTo("TR-2026-0001");
	}

	@Test
	void sendingTheSameDetailsAgainChangesNothing() {
		EquipmentTransfer transfer = requested(toHeadOffice());

		assertThat(transfer.changeDetails(toHeadOffice(), PLACE_NAMES)).isEmpty();
		// Spaces around the text are not a change either.
		assertThat(transfer.changeDetails(new TransferDetails("  Desktop computer, Dell OptiPlex 3080 ",
				" BOR/INV/2021/0456", "Power cable and keyboard ",
				"For inspection at Head Office, as asked in letter BOR/IT/2026/118.",
				TransferPlace.location(POLONNARUWA), TransferPlace.location(HEAD_OFFICE)), PLACE_NAMES))
			.isEmpty();
	}

	@Test
	void aCorrectionThatMakesNoSenseIsRefusedAndLeavesTheTransferAsItWas() {
		EquipmentTransfer transfer = requested(toHeadOffice());

		assertRefused(() -> transfer.changeDetails(
				details(TransferPlace.location(HEAD_OFFICE), TransferPlace.location(HEAD_OFFICE)), PLACE_NAMES),
				"transfer.same-place");
		assertRefused(
				() -> transfer.changeDetails(
						details(TransferPlace.outside("Shop A"), TransferPlace.outside("Shop B")), PLACE_NAMES),
				"transfer.both-outside");
		assertRefused(() -> transfer.changeDetails(
				details(new TransferPlace(null, null), TransferPlace.location(HEAD_OFFICE)), PLACE_NAMES),
				"transfer.place-invalid");

		assertThat(transfer.getFrom()).isEqualTo(TransferPlace.location(POLONNARUWA));
		assertThat(transfer.getTo()).isEqualTo(TransferPlace.location(HEAD_OFFICE));
	}

	@Test
	void transferNumbersAreWrittenWithTheYearAndFourDigits() {
		assertThat(TransferNumbers.format(2026, 15)).isEqualTo("TR-2026-0015");
		assertThat(TransferNumbers.format(2027, 1)).isEqualTo("TR-2027-0001");
		assertThat(TransferNumbers.format(2026, 12345)).isEqualTo("TR-2026-12345");
	}

}
