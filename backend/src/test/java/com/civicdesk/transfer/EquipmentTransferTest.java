package com.civicdesk.transfer;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import com.civicdesk.shared.error.DomainException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What a transfer must say, which journeys make sense, what a correction reports, and how a
 * transfer is followed until the item arrives or the transfer is called off.
 */
class EquipmentTransferTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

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

	private static final Function<UUID, String> ASSET_NUMBERS = (assetId) -> "AST-0042";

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
				PLACE_NAMES, ASSET_NUMBERS);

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

		assertThat(transfer.changeDetails(toHeadOffice(), PLACE_NAMES, ASSET_NUMBERS)).isEmpty();
		// Spaces around the text are not a change either.
		assertThat(transfer.changeDetails(new TransferDetails("  Desktop computer, Dell OptiPlex 3080 ",
				" BOR/INV/2021/0456", "Power cable and keyboard ",
				"For inspection at Head Office, as asked in letter BOR/IT/2026/118.",
				TransferPlace.location(POLONNARUWA), TransferPlace.location(HEAD_OFFICE)), PLACE_NAMES, ASSET_NUMBERS))
			.isEmpty();
	}

	@Test
	void aCorrectionThatMakesNoSenseIsRefusedAndLeavesTheTransferAsItWas() {
		EquipmentTransfer transfer = requested(toHeadOffice());

		assertRefused(() -> transfer.changeDetails(
				details(TransferPlace.location(HEAD_OFFICE), TransferPlace.location(HEAD_OFFICE)), PLACE_NAMES, ASSET_NUMBERS),
				"transfer.same-place");
		assertRefused(
				() -> transfer.changeDetails(
						details(TransferPlace.outside("Shop A"), TransferPlace.outside("Shop B")), PLACE_NAMES, ASSET_NUMBERS),
				"transfer.both-outside");
		assertRefused(() -> transfer.changeDetails(
				details(new TransferPlace(null, null), TransferPlace.location(HEAD_OFFICE)), PLACE_NAMES, ASSET_NUMBERS),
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

	// --- leaving and arriving ---------------------------------------------------------------

	private static TransferDispatch leftOn(LocalDate day) {
		return new TransferDispatch(day, "K. Perera", "S. Bandara (driver)", "Screen cracked at one corner");
	}

	private static TransferReceipt arrivedOn(LocalDate day) {
		return new TransferReceipt(day, "N. Silva", null, "As described");
	}

	private static EquipmentTransfer dispatched() {
		EquipmentTransfer transfer = requested(toHeadOffice());
		transfer.dispatch(leftOn(TODAY.minusDays(3)), TODAY);
		return transfer;
	}

	private static EquipmentTransfer received() {
		EquipmentTransfer transfer = dispatched();
		transfer.receive(arrivedOn(TODAY.minusDays(1)), TODAY);
		return transfer;
	}

	@Test
	void aRequestedTransferSaysNothingAboutLeavingOrArriving() {
		EquipmentTransfer transfer = requested(toHeadOffice());

		assertThat(transfer.getDispatch()).isNull();
		assertThat(transfer.getReceipt()).isNull();
		assertThat(transfer.getClosedReason()).isNull();
		assertThat(transfer.getCaseId()).isNull();
		assertThat(transfer.getStatus().hasLeft()).isFalse();
	}

	@Test
	void recordingTheDispatchMarksTheTransferAsDispatched() {
		EquipmentTransfer transfer = requested(toHeadOffice());

		transfer.dispatch(new TransferDispatch(TODAY, "  K. Perera ", "   ", null), TODAY);

		assertThat(transfer.getStatus()).isEqualTo(TransferStatus.DISPATCHED);
		assertThat(transfer.getStatus().hasLeft()).isTrue();
		assertThat(transfer.getDispatch()).isEqualTo(new TransferDispatch(TODAY, "K. Perera", null, null));
		assertThat(transfer.getReceipt()).isNull();
		assertRefused(() -> transfer.dispatch(leftOn(TODAY), TODAY), "transfer.already-dispatched");
	}

	@Test
	void anItemCannotLeaveInTheFutureOrWithoutSayingWhoHandedItOver() {
		EquipmentTransfer transfer = requested(toHeadOffice());

		assertRefused(() -> transfer.dispatch(leftOn(TODAY.plusDays(1)), TODAY), "transfer.date-in-future");
		assertThatThrownBy(() -> transfer.dispatch(new TransferDispatch(TODAY, "  ", null, null), TODAY))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> transfer.dispatch(new TransferDispatch(null, "K. Perera", null, null), TODAY))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(transfer.getStatus()).isEqualTo(TransferStatus.REQUESTED);
		assertThat(transfer.getDispatch()).isNull();
	}

	@Test
	void onlyAnItemThatLeftCanArriveAndNotBeforeItLeft() {
		EquipmentTransfer notYetGone = requested(toHeadOffice());
		assertRefused(() -> notYetGone.receive(arrivedOn(TODAY), TODAY), "transfer.not-dispatched");

		EquipmentTransfer transfer = dispatched();
		assertRefused(() -> transfer.receive(arrivedOn(TODAY.minusDays(4)), TODAY),
				"transfer.received-before-dispatched");
		assertRefused(() -> transfer.receive(arrivedOn(TODAY.plusDays(1)), TODAY), "transfer.date-in-future");
		assertThatThrownBy(() -> transfer.receive(new TransferReceipt(TODAY, " ", null, null), TODAY))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(transfer.getStatus()).isEqualTo(TransferStatus.DISPATCHED);

		// The same day it left is fine.
		transfer.receive(arrivedOn(TODAY.minusDays(3)), TODAY);
		assertThat(transfer.getStatus()).isEqualTo(TransferStatus.RECEIVED);
		assertThat(transfer.getReceipt()).isEqualTo(new TransferReceipt(TODAY.minusDays(3), "N. Silva", null, "As described"));
		assertRefused(() -> transfer.receive(arrivedOn(TODAY), TODAY), "transfer.already-received");
	}

	@Test
	void whatWasRecordedAboutLeavingAndArrivingCanBeCorrected() {
		EquipmentTransfer transfer = received();

		assertThat(transfer.correctDispatch(leftOn(TODAY.minusDays(3)), TODAY)).isEmpty();
		assertThat(transfer.correctDispatch(
				new TransferDispatch(TODAY.minusDays(2), "K. Perera", null, "Screen cracked at two corners"), TODAY))
			.containsExactly("Dispatched on: " + TODAY.minusDays(3) + " → " + TODAY.minusDays(2),
					"Carried by: S. Bandara (driver) → (none)", "Dispatch note changed");
		assertThat(transfer.correctReceipt(arrivedOn(TODAY.minusDays(1)), TODAY)).isEmpty();
		assertThat(transfer.correctReceipt(new TransferReceipt(TODAY, "M. Fernando", null, "As described"), TODAY))
			.containsExactly("Received on: " + TODAY.minusDays(1) + " → " + TODAY, "Received by: N. Silva → M. Fernando");

		assertThat(transfer.getStatus()).isEqualTo(TransferStatus.RECEIVED);
		assertThat(transfer.getDispatch().dispatchedOn()).isEqualTo(TODAY.minusDays(2));
		assertThat(transfer.getReceipt().receivedBy()).isEqualTo("M. Fernando");
	}

	@Test
	void aCorrectionCannotMakeTheItemArriveBeforeItLeft() {
		EquipmentTransfer transfer = received();

		assertRefused(() -> transfer.correctDispatch(leftOn(TODAY), TODAY), "transfer.received-before-dispatched");
		assertRefused(() -> transfer.correctReceipt(arrivedOn(TODAY.minusDays(5)), TODAY),
				"transfer.received-before-dispatched");
		assertRefused(() -> transfer.correctDispatch(leftOn(TODAY.plusDays(1)), TODAY), "transfer.date-in-future");
		assertRefused(() -> requested(toHeadOffice()).correctDispatch(leftOn(TODAY), TODAY),
				"transfer.not-dispatched");
		assertRefused(() -> dispatched().correctReceipt(arrivedOn(TODAY), TODAY), "transfer.not-received");
		assertThat(transfer.getDispatch().dispatchedOn()).isEqualTo(TODAY.minusDays(3));
		assertThat(transfer.getReceipt().receivedOn()).isEqualTo(TODAY.minusDays(1));
	}

	@Test
	void onceTheItemHasLeftItsRouteIsFixedButTheRestCanStillBeCorrected() {
		EquipmentTransfer transfer = dispatched();

		assertRefused(() -> transfer.changeDetails(
				details(TransferPlace.location(KANDY), TransferPlace.location(HEAD_OFFICE)), PLACE_NAMES, ASSET_NUMBERS),
				"transfer.route-fixed");
		assertRefused(() -> transfer.changeDetails(
				details(TransferPlace.location(POLONNARUWA), TransferPlace.outside("ABC Computers")), PLACE_NAMES, ASSET_NUMBERS),
				"transfer.route-fixed");
		assertThat(transfer.changeDetails(
				new TransferDetails("Desktop computer, Dell OptiPlex 3090", "BOR/INV/2021/0456",
						"Power cable and keyboard", "For inspection at Head Office, as asked in letter BOR/IT/2026/118.",
						TransferPlace.location(POLONNARUWA), TransferPlace.location(HEAD_OFFICE)),
				PLACE_NAMES, ASSET_NUMBERS))
			.containsExactly("Item: Desktop computer, Dell OptiPlex 3080 → Desktop computer, Dell OptiPlex 3090");
		assertThat(transfer.getFrom()).isEqualTo(TransferPlace.location(POLONNARUWA));
	}

	// --- cancelling and withdrawing ---------------------------------------------------------

	@Test
	void aTransferIsCancelledOnlyWhileTheItemIsStillWhereItWas() {
		EquipmentTransfer transfer = requested(toHeadOffice());

		assertThatThrownBy(() -> transfer.cancel("   ")).isInstanceOf(IllegalArgumentException.class);
		transfer.cancel("  Repaired on site instead  ");

		assertThat(transfer.getStatus()).isEqualTo(TransferStatus.CANCELLED);
		assertThat(transfer.getClosedReason()).isEqualTo("Repaired on site instead");
		assertRefused(() -> dispatched().cancel("Too late"), "transfer.already-dispatched");
		assertRefused(() -> received().cancel("Too late"), "transfer.already-dispatched");
	}

	@Test
	void aTransferEnteredByMistakeIsWithdrawnAtAnyStageAndKeepsWhatItSaid() {
		EquipmentTransfer early = requested(toHeadOffice());
		EquipmentTransfer late = received();

		early.withdraw("Entered twice");
		late.withdraw("  Wrong computer  ");

		assertThat(early.getStatus()).isEqualTo(TransferStatus.WITHDRAWN);
		assertThat(early.getDispatch()).isNull();
		assertThat(late.getStatus()).isEqualTo(TransferStatus.WITHDRAWN);
		assertThat(late.getClosedReason()).isEqualTo("Wrong computer");
		assertThat(late.getDispatch()).isEqualTo(leftOn(TODAY.minusDays(3)));
		assertThat(late.getReceipt()).isEqualTo(arrivedOn(TODAY.minusDays(1)));
		assertThatThrownBy(() -> dispatched().withdraw(null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void nothingMoreCanBeDoneToACancelledOrWithdrawnTransfer() {
		EquipmentTransfer cancelled = requested(toHeadOffice());
		cancelled.cancel("No longer needed");
		EquipmentTransfer withdrawn = dispatched();
		withdrawn.withdraw("Entered twice");

		assertLeftAlone(cancelled, "transfer.cancelled");
		assertLeftAlone(withdrawn, "transfer.withdrawn");
		assertThat(cancelled.getClosedReason()).isEqualTo("No longer needed");
		assertThat(withdrawn.getClosedReason()).isEqualTo("Entered twice");
	}

	private static void assertLeftAlone(EquipmentTransfer transfer, String code) {
		assertRefused(() -> transfer.changeDetails(toHeadOffice(), PLACE_NAMES, ASSET_NUMBERS), code);
		assertRefused(() -> transfer.dispatch(leftOn(TODAY), TODAY), code);
		assertRefused(() -> transfer.correctDispatch(leftOn(TODAY), TODAY), code);
		assertRefused(() -> transfer.receive(arrivedOn(TODAY), TODAY), code);
		assertRefused(() -> transfer.correctReceipt(arrivedOn(TODAY), TODAY), code);
		assertRefused(() -> transfer.cancel("Again"), code);
		assertRefused(() -> transfer.withdraw("Again"), code);
		assertRefused(() -> transfer.linkToCase(UUID.randomUUID()), code);
		assertRefused(transfer::unlinkFromCase, code);
	}

	// --- belonging to a case ----------------------------------------------------------------

	@Test
	void aTransferBelongsToOneCaseAtMost() {
		EquipmentTransfer transfer = requested(toHeadOffice());
		UUID caseId = UUID.randomUUID();

		assertRefused(transfer::unlinkFromCase, "transfer.case-not-linked");
		assertThat(transfer.linkToCase(caseId)).isTrue();
		assertThat(transfer.linkToCase(caseId)).isFalse();
		assertRefused(() -> transfer.linkToCase(UUID.randomUUID()), "transfer.already-linked");
		assertThat(transfer.getCaseId()).isEqualTo(caseId);

		assertThat(transfer.unlinkFromCase()).isEqualTo(caseId);
		assertThat(transfer.getCaseId()).isNull();
		assertThat(transfer.linkToCase(UUID.randomUUID())).isTrue();
	}

	// --- the way back -----------------------------------------------------------------------

	/** A transfer that arrived at Head Office and is on record, so it has an id to refer to. */
	private static EquipmentTransfer arrivedAtHeadOffice() {
		EquipmentTransfer original = received();
		ReflectionTestUtils.setField(original, "id", UUID.randomUUID());
		original.linkToCase(UUID.randomUUID());
		return original;
	}

	private static EquipmentTransfer returnOf(EquipmentTransfer original) {
		return EquipmentTransfer.returning(original, "TR-2026-0002", "Repaired; to go back to the centre.", null,
				REQUESTER);
	}

	@Test
	void aReturnIsTheSameItemGoingTheOtherWayUnderTheSameCase() {
		EquipmentTransfer original = arrivedAtHeadOffice();

		EquipmentTransfer back = returnOf(original);

		assertThat(back.isReturn()).isTrue();
		assertThat(back.getReturnOf()).isEqualTo(original.getId());
		assertThat(back.getTransferNumber()).isEqualTo("TR-2026-0002");
		assertThat(back.getStatus()).isEqualTo(TransferStatus.REQUESTED);
		assertThat(back.getItemDescription()).isEqualTo(original.getItemDescription());
		assertThat(back.getItemIdentifier()).isEqualTo(original.getItemIdentifier());
		assertThat(back.getAccessories()).isEqualTo("Power cable and keyboard");
		assertThat(back.getReason()).isEqualTo("Repaired; to go back to the centre.");
		assertThat(back.getFrom()).isEqualTo(TransferPlace.location(HEAD_OFFICE));
		assertThat(back.getTo()).isEqualTo(TransferPlace.location(POLONNARUWA));
		assertThat(back.getCaseId()).isEqualTo(original.getCaseId());
		assertThat(back.getDispatch()).isNull();
		assertThat(back.getReceipt()).isNull();
		// The transfer that brought the item is left as it was.
		assertThat(original.isReturn()).isFalse();
		assertThat(original.getStatus()).isEqualTo(TransferStatus.RECEIVED);
	}

	@Test
	void whatTravelsBackCanDifferFromWhatCame() {
		EquipmentTransfer original = arrivedAtHeadOffice();

		assertThat(EquipmentTransfer.returning(original, "TR-2026-0002", "Repaired.", "  Power cable only  ", REQUESTER)
			.getAccessories()).isEqualTo("Power cable only");
		assertThat(EquipmentTransfer.returning(original, "TR-2026-0002", "Repaired.", "   ", REQUESTER)
			.getAccessories()).isEqualTo("Power cable and keyboard");
		assertThatThrownBy(() -> EquipmentTransfer.returning(original, "TR-2026-0002", "  ", null, REQUESTER))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void onlyAnItemThatHasArrivedCanBeSentBackAndAReturnIsNotSentBackAgain() {
		EquipmentTransfer notYetGone = requested(toHeadOffice());
		EquipmentTransfer onItsWay = dispatched();
		EquipmentTransfer cancelled = requested(toHeadOffice());
		cancelled.cancel("No longer needed");
		EquipmentTransfer withdrawn = received();
		withdrawn.withdraw("Entered twice");
		EquipmentTransfer back = returnOf(arrivedAtHeadOffice());
		ReflectionTestUtils.setField(back, "id", UUID.randomUUID());
		back.dispatch(leftOn(TODAY.minusDays(1)), TODAY);
		back.receive(arrivedOn(TODAY), TODAY);

		assertRefused(() -> returnOf(notYetGone), "transfer.not-received");
		assertRefused(() -> returnOf(onItsWay), "transfer.not-received");
		assertRefused(() -> returnOf(cancelled), "transfer.cancelled");
		assertRefused(() -> returnOf(withdrawn), "transfer.withdrawn");
		assertRefused(() -> returnOf(back), "transfer.is-return");
	}

	@Test
	void aReturnAlwaysGoesBackTheWayTheItemCame() {
		EquipmentTransfer back = returnOf(arrivedAtHeadOffice());

		// Even before it has left, its route is not open to change.
		assertRefused(() -> back.changeDetails(
				details(TransferPlace.location(HEAD_OFFICE), TransferPlace.location(KANDY)), PLACE_NAMES, ASSET_NUMBERS),
				"transfer.route-fixed");
		assertThatThrownBy(() -> back.changeDetails(
				details(TransferPlace.location(HEAD_OFFICE), TransferPlace.location(KANDY)), PLACE_NAMES, ASSET_NUMBERS))
			.hasMessageContaining("A return goes back the way the item came");
		// The rest can still be put right.
		assertThat(back.changeDetails(new TransferDetails("Desktop computer, Dell OptiPlex 3080", "BOR/INV/2021/0456",
				"Power cable only", "Repaired; to go back to the centre.", TransferPlace.location(HEAD_OFFICE),
				TransferPlace.location(POLONNARUWA)), PLACE_NAMES, ASSET_NUMBERS))
			.containsExactly("Accessories: Power cable and keyboard → Power cable only");
	}

	@Test
	void whoTheItemWasHandedBackToIsRecordedOnlyForAReturnAndCanBeAddedLater() {
		EquipmentTransfer back = returnOf(arrivedAtHeadOffice());
		back.dispatch(leftOn(TODAY.minusDays(1)), TODAY);

		// Taken in at the centre; the officer who uses it is not there yet.
		back.receive(new TransferReceipt(TODAY, "The storekeeper", "   ", null), TODAY);
		assertThat(back.getReceipt().handedBackTo()).isNull();

		assertThat(back.correctReceipt(new TransferReceipt(TODAY, "The storekeeper", "  S. Fernando ", null), TODAY))
			.containsExactly("Handed back to: (none) → S. Fernando");
		assertThat(back.getReceipt())
			.isEqualTo(new TransferReceipt(TODAY, "The storekeeper", "S. Fernando", null));
		assertThat(back.getStatus()).isEqualTo(TransferStatus.RECEIVED);

		// On the way out there is nobody to hand anything back to.
		EquipmentTransfer out = dispatched();
		assertRefused(() -> out.receive(new TransferReceipt(TODAY, "N. Silva", "S. Fernando", null), TODAY),
				"transfer.not-a-return");
		assertThat(out.getStatus()).isEqualTo(TransferStatus.DISPATCHED);
		EquipmentTransfer arrived = received();
		assertRefused(
				() -> arrived.correctReceipt(new TransferReceipt(TODAY, "N. Silva", "S. Fernando", null), TODAY),
				"transfer.not-a-return");
		assertThat(arrived.getReceipt().handedBackTo()).isNull();
	}

	// --- naming an asset ---------------------------------------------------------------------

	private static final UUID ASSET = UUID.randomUUID();

	private static TransferDetails moving(UUID assetId) {
		return toHeadOffice().about("Desktop computer, Dell OptiPlex 3080", "BOR/INV/2021/0456", assetId);
	}

	@Test
	void aTransferCanNameTheAssetItMovesOrOnlyDescribeTheItem() {
		assertThat(requested(toHeadOffice()).getAssetId()).isNull();
		assertThat(requested(moving(ASSET)).getAssetId()).isEqualTo(ASSET);
	}

	@Test
	void whileTheItemHasNotLeftTheAssetCanBeNamedChangedOrTakenOff() {
		EquipmentTransfer transfer = requested(toHeadOffice());

		assertThat(transfer.changeDetails(moving(ASSET), PLACE_NAMES, ASSET_NUMBERS))
			.containsExactly("Asset: (none) → AST-0042");
		assertThat(transfer.getAssetId()).isEqualTo(ASSET);
		assertThat(transfer.changeDetails(moving(ASSET), PLACE_NAMES, ASSET_NUMBERS)).isEmpty();
		assertThat(transfer.changeDetails(toHeadOffice(), PLACE_NAMES, ASSET_NUMBERS))
			.containsExactly("Asset: AST-0042 → (none)");
		assertThat(transfer.getAssetId()).isNull();
	}

	@Test
	void onceTheItemHasLeftTheAssetItNamesIsFixed() {
		EquipmentTransfer named = requested(moving(ASSET));
		named.dispatch(leftOn(TODAY.minusDays(3)), TODAY);
		EquipmentTransfer unnamed = dispatched();

		assertRefused(() -> named.changeDetails(toHeadOffice(), PLACE_NAMES, ASSET_NUMBERS), "transfer.asset-fixed");
		assertRefused(() -> named.changeDetails(moving(UUID.randomUUID()), PLACE_NAMES, ASSET_NUMBERS),
				"transfer.asset-fixed");
		assertRefused(() -> unnamed.changeDetails(moving(ASSET), PLACE_NAMES, ASSET_NUMBERS), "transfer.asset-fixed");
		assertThat(named.getAssetId()).isEqualTo(ASSET);
		assertThat(unnamed.getAssetId()).isNull();
		// Everything else can still be corrected while it names the same asset.
		assertThat(named.changeDetails(
				new TransferDetails("Desktop computer, Dell OptiPlex 3080", "BOR/INV/2021/0456", "Power cable only",
						"For inspection at Head Office, as asked in letter BOR/IT/2026/118.",
						TransferPlace.location(POLONNARUWA), TransferPlace.location(HEAD_OFFICE), ASSET),
				PLACE_NAMES, ASSET_NUMBERS))
			.containsExactly("Accessories: Power cable and keyboard → Power cable only");
	}

	@Test
	void aReturnCarriesTheSameAssetBackAndCannotNameAnother() {
		EquipmentTransfer original = requested(moving(ASSET));
		original.dispatch(leftOn(TODAY.minusDays(3)), TODAY);
		original.receive(arrivedOn(TODAY.minusDays(1)), TODAY);
		ReflectionTestUtils.setField(original, "id", UUID.randomUUID());

		EquipmentTransfer back = returnOf(original);

		assertThat(back.getAssetId()).isEqualTo(ASSET);
		assertRefused(() -> back.changeDetails(new TransferDetails(back.getItemDescription(), back.getItemIdentifier(),
				back.getAccessories(), back.getReason(), back.getFrom(), back.getTo(), null), PLACE_NAMES, ASSET_NUMBERS),
				"transfer.asset-fixed");
		assertThat(back.getAssetId()).isEqualTo(ASSET);
	}

}
