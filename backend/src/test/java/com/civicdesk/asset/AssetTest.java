package com.civicdesk.asset;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.civicdesk.shared.error.DomainException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What an asset's entry must say, which dates make sense, what a correction reports, and what
 * becomes of an entry made by mistake.
 */
class AssetTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

	private static final UUID REGISTRAR = UUID.randomUUID();

	private static final UUID HEAD_OFFICE = UUID.randomUUID();

	private static AssetDetails details(LocalDate purchasedOn, LocalDate warrantyUntil) {
		return new AssetDetails(AssetCategory.DESKTOP, "Dell OptiPlex 3080", "BOR/INV/2021/0456", "7XK2M93",
				purchasedOn, "Metropolitan Computers (Pvt) Ltd", new BigDecimal("185000"), "PO/2021/118", warrantyUntil,
				"8 GB RAM, 256 GB SSD");
	}

	private static AssetDetails details() {
		return details(LocalDate.of(2021, 3, 15), LocalDate.of(2024, 3, 14));
	}

	private static AssetDetails only(AssetCategory category, String description) {
		return new AssetDetails(category, description, null, null, null, null, null, null, null, null);
	}

	private static Asset registered(AssetDetails details) {
		return Asset.register("AST-0001", details, AssetStatus.IN_USE, AssetCondition.GOOD, HEAD_OFFICE, REGISTRAR,
				TODAY);
	}

	private static void assertRefused(ThrowingCallable attempt, String code) {
		assertThatThrownBy(attempt).isInstanceOfSatisfying(DomainException.class,
				(ex) -> assertThat(ex.code()).isEqualTo(code));
	}

	// --- registering -------------------------------------------------------------------------

	@Test
	void anAssetIsRegisteredWithEverythingThatWasWrittenDown() {
		Asset asset = registered(details());

		assertThat(asset.getAssetNumber()).isEqualTo("AST-0001");
		assertThat(asset.getStatus()).isEqualTo(AssetStatus.IN_USE);
		assertThat(asset.getCategory()).isEqualTo(AssetCategory.DESKTOP);
		assertThat(asset.getDescription()).isEqualTo("Dell OptiPlex 3080");
		assertThat(asset.getInventoryNumber()).isEqualTo("BOR/INV/2021/0456");
		assertThat(asset.getSerialNumber()).isEqualTo("7XK2M93");
		assertThat(asset.getCondition()).isEqualTo(AssetCondition.GOOD);
		assertThat(asset.getLocationId()).isEqualTo(HEAD_OFFICE);
		assertThat(asset.getPurchasedOn()).isEqualTo(LocalDate.of(2021, 3, 15));
		assertThat(asset.getSupplier()).isEqualTo("Metropolitan Computers (Pvt) Ltd");
		assertThat(asset.getPurchaseCost()).isEqualTo(new BigDecimal("185000.00"));
		assertThat(asset.getPurchaseReference()).isEqualTo("PO/2021/118");
		assertThat(asset.getWarrantyUntil()).isEqualTo(LocalDate.of(2024, 3, 14));
		assertThat(asset.getNotes()).isEqualTo("8 GB RAM, 256 GB SSD");
		assertThat(asset.getRegisteredBy()).isEqualTo(REGISTRAR);
		assertThat(asset.getWithdrawnReason()).isNull();
		assertThat(asset.described()).isEqualTo("AST-0001: Dell OptiPlex 3080 (BOR/INV/2021/0456)");
	}

	@Test
	void onlyTheCategoryAndTheDescriptionAreNeeded() {
		Asset asset = registered(only(AssetCategory.OTHER, "Label printer"));

		assertThat(asset.getInventoryNumber()).isNull();
		assertThat(asset.getPurchaseCost()).isNull();
		assertThat(asset.warrantyState(TODAY)).isEqualTo(WarrantyState.NOT_RECORDED);
		assertThat(asset.described()).isEqualTo("AST-0001: Label printer");
		assertThatThrownBy(() -> registered(only(null, "Label printer"))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> registered(only(AssetCategory.OTHER, "   ")))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Asset.register("AST-0001", details(), AssetStatus.IN_USE, AssetCondition.GOOD, null,
				REGISTRAR, TODAY))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void textIsTidiedAndEmptyTextCountsAsAbsent() {
		AssetDetails details = new AssetDetails(AssetCategory.PRINTER, "  HP LaserJet Pro M404dn ", "  ", " SN-88 ", null,
				"", null, " GRN/55 ", null, " \n ");

		assertThat(details.description()).isEqualTo("HP LaserJet Pro M404dn");
		assertThat(details.inventoryNumber()).isNull();
		assertThat(details.serialNumber()).isEqualTo("SN-88");
		assertThat(details.supplier()).isNull();
		assertThat(details.purchaseReference()).isEqualTo("GRN/55");
		assertThat(details.notes()).isNull();
	}

	@Test
	void aCostIsAlwaysRupeesAndCents() {
		assertThat(details().purchaseCost()).isEqualTo(new BigDecimal("185000.00"));
		assertThat(costing("185000.5").purchaseCost()).isEqualTo(new BigDecimal("185000.50"));
		assertThat(costing("0").purchaseCost()).isEqualTo(new BigDecimal("0.00"));
		assertThat(costing("1.500").purchaseCost()).isEqualTo(new BigDecimal("1.50"));
		assertThatThrownBy(() -> costing("185000.505")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> registered(costing("-1"))).isInstanceOf(IllegalArgumentException.class);
	}

	private static AssetDetails costing(String cost) {
		return new AssetDetails(AssetCategory.MONITOR, "Monitor", null, null, null, null, new BigDecimal(cost), null,
				null, null);
	}

	@Test
	void nothingIsRegisteredAsAMistakeOrAsAlreadyGone() {
		for (AssetStatus status : List.of(AssetStatus.IN_USE, AssetStatus.IN_STORE, AssetStatus.UNDER_REPAIR)) {
			assertThat(Asset
				.register("AST-0001", details(), status, AssetCondition.NOT_WORKING, HEAD_OFFICE, REGISTRAR, TODAY)
				.getStatus()).isEqualTo(status);
		}
		for (AssetStatus closed : List.of(AssetStatus.WITHDRAWN, AssetStatus.DISPOSED)) {
			assertRefused(() -> Asset.register("AST-0001", details(), closed, AssetCondition.GOOD, HEAD_OFFICE,
					REGISTRAR, TODAY), "asset.status-invalid");
		}
	}

	// --- dates -------------------------------------------------------------------------------

	@Test
	void anAssetIsNotBoughtInTheFutureAndItsWarrantyDoesNotEndBeforeItWasBought() {
		assertThat(registered(details(TODAY, TODAY)).getPurchasedOn()).isEqualTo(TODAY);
		assertRefused(() -> registered(details(TODAY.plusDays(1), null)), "asset.date-in-future");
		assertRefused(() -> registered(details(LocalDate.of(2021, 3, 15), LocalDate.of(2021, 3, 14))),
				"asset.warranty-before-purchase");
		// A warranty may be known without the day of purchase, and may end in the future.
		assertThat(registered(details(null, TODAY.plusYears(2))).getWarrantyUntil()).isEqualTo(TODAY.plusYears(2));
	}

	@ParameterizedTest
	@CsvSource({ "2026-12-19, EXPIRED", "2026-12-20, UNDER_WARRANTY", "2026-12-21, UNDER_WARRANTY",
			"2029-01-01, UNDER_WARRANTY", "2021-01-01, EXPIRED" })
	void theWarrantyHoldsThroughItsLastDay(LocalDate warrantyUntil, WarrantyState expected) {
		assertThat(registered(details(null, warrantyUntil)).warrantyState(TODAY)).isEqualTo(expected);
	}

	// --- corrections -------------------------------------------------------------------------

	@Test
	void aCorrectionSaysWhatChanged() {
		Asset asset = registered(details());

		List<String> changes = asset.changeDetails(new AssetDetails(AssetCategory.LAPTOP, "Dell Latitude 5420",
				"BOR/INV/2021/0465", null, LocalDate.of(2021, 4, 1), "Metropolitan Computers (Pvt) Ltd",
				new BigDecimal("210000.50"), "PO/2021/118", LocalDate.of(2024, 3, 31), "16 GB RAM"), TODAY);

		assertThat(changes).containsExactly("Category: Desktop computer → Laptop",
				"Description: Dell OptiPlex 3080 → Dell Latitude 5420",
				"Inventory number: BOR/INV/2021/0456 → BOR/INV/2021/0465", "Serial number: 7XK2M93 → (none)",
				"Purchased on: 2021-03-15 → 2021-04-01", "Purchase cost: 185000.00 → 210000.50",
				"Warranty until: 2024-03-14 → 2024-03-31", "Notes changed");
		assertThat(asset.getCategory()).isEqualTo(AssetCategory.LAPTOP);
		assertThat(asset.getSerialNumber()).isNull();
		assertThat(asset.getPurchaseCost()).isEqualTo(new BigDecimal("210000.50"));
		// What a correction does not touch.
		assertThat(asset.getAssetNumber()).isEqualTo("AST-0001");
		assertThat(asset.getStatus()).isEqualTo(AssetStatus.IN_USE);
		assertThat(asset.getLocationId()).isEqualTo(HEAD_OFFICE);
	}

	@Test
	void theSameDetailsAgainChangeNothingHoweverTheCostIsWritten() {
		Asset asset = registered(details());
		AssetDetails same = new AssetDetails(AssetCategory.DESKTOP, " Dell OptiPlex 3080 ", "BOR/INV/2021/0456",
				"7XK2M93", LocalDate.of(2021, 3, 15), "Metropolitan Computers (Pvt) Ltd", new BigDecimal("185000.0"),
				"PO/2021/118", LocalDate.of(2024, 3, 14), "8 GB RAM, 256 GB SSD");

		assertThat(asset.changeDetails(same, TODAY)).isEmpty();
	}

	@Test
	void aCorrectionThatBreaksTheRulesLeavesTheEntryAlone() {
		Asset asset = registered(details());

		assertRefused(() -> asset.changeDetails(details(TODAY.plusDays(1), null), TODAY), "asset.date-in-future");
		assertRefused(() -> asset.changeDetails(details(TODAY, TODAY.minusDays(1)), TODAY),
				"asset.warranty-before-purchase");
		assertThat(asset.getPurchasedOn()).isEqualTo(LocalDate.of(2021, 3, 15));
		assertThat(asset.getWarrantyUntil()).isEqualTo(LocalDate.of(2024, 3, 14));
	}

	// --- entered by mistake ------------------------------------------------------------------

	@Test
	void anEntryMadeByMistakeIsWithdrawnWithAReasonAndThenLeftAlone() {
		Asset asset = registered(details());

		assertThatThrownBy(() -> asset.withdraw("  ")).isInstanceOf(IllegalArgumentException.class);
		assertThat(asset.getStatus()).isEqualTo(AssetStatus.IN_USE);
		asset.withdraw("  Entered twice; see AST-0002. ");

		assertThat(asset.getStatus()).isEqualTo(AssetStatus.WITHDRAWN);
		assertThat(asset.getWithdrawnReason()).isEqualTo("Entered twice; see AST-0002.");
		// It keeps what it said.
		assertThat(asset.getInventoryNumber()).isEqualTo("BOR/INV/2021/0456");
		assertRefused(() -> asset.withdraw("Again"), "asset.withdrawn");
		assertRefused(() -> asset.changeDetails(details(), TODAY), "asset.withdrawn");
		assertRefused(asset::requireOpen, "asset.withdrawn");
		assertThat(asset.getWithdrawnReason()).isEqualTo("Entered twice; see AST-0002.");
	}

	// --- what it is used for, the state it is in, where it is kept ---------------------------

	@Test
	void aChangeOfStatusSaysWhatItWasAndWhatItIs() {
		Asset asset = registered(details());

		assertThat(asset.changeStatus(AssetStatus.UNDER_REPAIR, false)).isEqualTo("In use → Under repair");
		assertThat(asset.getStatus()).isEqualTo(AssetStatus.UNDER_REPAIR);
		assertThat(asset.changeStatus(AssetStatus.UNDER_REPAIR, false)).isNull();
		assertThat(asset.changeStatus(AssetStatus.IN_STORE, false)).isEqualTo("Under repair → In store");
		assertThat(asset.changeStatus(AssetStatus.IN_USE, true)).isEqualTo("In store → In use");
	}

	@Test
	void anAssetThatSomeoneHoldsIsNotInStore() {
		Asset asset = registered(details());

		assertRefused(() -> asset.changeStatus(AssetStatus.IN_STORE, true), "asset.assigned");
		assertThat(asset.getStatus()).isEqualTo(AssetStatus.IN_USE);
		// It may be under repair while they wait for it, and in use without anyone's name on it.
		assertThat(asset.changeStatus(AssetStatus.UNDER_REPAIR, true)).isNotNull();
		assertThat(asset.changeStatus(AssetStatus.IN_USE, false)).isNotNull();
	}

	@Test
	void disposingAndWithdrawingAreNotAChangeOfStatus() {
		Asset asset = registered(details());

		assertRefused(() -> asset.changeStatus(AssetStatus.DISPOSED, false), "asset.status-invalid");
		assertRefused(() -> asset.changeStatus(AssetStatus.WITHDRAWN, false), "asset.status-invalid");
		assertThat(asset.getStatus()).isEqualTo(AssetStatus.IN_USE);
	}

	@Test
	void aChangeOfConditionSaysWhatItWasAndWhatItIs() {
		Asset asset = registered(details());

		assertThat(asset.changeCondition(AssetCondition.NOT_WORKING)).isEqualTo("Good → Not working");
		assertThat(asset.getCondition()).isEqualTo(AssetCondition.NOT_WORKING);
		assertThat(asset.changeCondition(AssetCondition.NOT_WORKING)).isNull();
	}

	@Test
	void movingAnAssetToWhereItAlreadyIsChangesNothing() {
		Asset asset = registered(details());
		UUID polonnaruwa = UUID.randomUUID();

		assertThat(asset.moveTo(HEAD_OFFICE)).isFalse();
		assertThat(asset.moveTo(polonnaruwa)).isTrue();
		assertThat(asset.getLocationId()).isEqualTo(polonnaruwa);
	}

	@Test
	void givingOutTakesAnAssetOutOfTheStoreAndTakingBackPutsItThere() {
		Asset asset = Asset.register("AST-0001", details(), AssetStatus.IN_STORE, AssetCondition.GOOD, HEAD_OFFICE,
				REGISTRAR, TODAY);

		asset.handedOut();
		assertThat(asset.getStatus()).isEqualTo(AssetStatus.IN_USE);
		asset.takenBack();
		assertThat(asset.getStatus()).isEqualTo(AssetStatus.IN_STORE);

		// What is under repair stays under repair, whoever's name is on it.
		asset.changeStatus(AssetStatus.UNDER_REPAIR, false);
		asset.handedOut();
		assertThat(asset.getStatus()).isEqualTo(AssetStatus.UNDER_REPAIR);
		asset.takenBack();
		assertThat(asset.getStatus()).isEqualTo(AssetStatus.UNDER_REPAIR);
	}

	// --- leaving the institution -------------------------------------------------------------

	private static AssetDisposal condemned(LocalDate on) {
		return new AssetDisposal(on, DisposalMethod.CONDEMNED, "  Beyond economical repair. ", " BOS/2026/14 ");
	}

	@Test
	void aDisposedAssetSaysWhenHowAndWhyAndKeepsWhatItSaid() {
		Asset asset = registered(details());

		asset.dispose(condemned(TODAY), TODAY);

		assertThat(asset.getStatus()).isEqualTo(AssetStatus.DISPOSED);
		assertThat(asset.getDisposal()).isEqualTo(new AssetDisposal(TODAY, DisposalMethod.CONDEMNED,
				"Beyond economical repair.", "BOS/2026/14"));
		assertThat(asset.getInventoryNumber()).isEqualTo("BOR/INV/2021/0456");
		assertThat(asset.getWithdrawnReason()).isNull();
	}

	@Test
	void anAssetThatHasNotLeftSaysNothingAboutLeaving() {
		assertThat(registered(details()).getDisposal()).isNull();
	}

	@Test
	void anAssetDoesNotLeaveInTheFutureOrBeforeItWasBought() {
		Asset asset = registered(details());

		assertRefused(() -> asset.dispose(condemned(TODAY.plusDays(1)), TODAY), "asset.date-in-future");
		assertRefused(() -> asset.dispose(condemned(LocalDate.of(2021, 3, 14)), TODAY),
				"asset.disposed-before-purchase");
		assertThat(asset.getStatus()).isEqualTo(AssetStatus.IN_USE);
		assertThat(asset.getDisposal()).isNull();
		// The day it was bought is early enough, and an asset with no purchase date can leave any day.
		asset.dispose(condemned(LocalDate.of(2021, 3, 15)), TODAY);
		registered(only(AssetCategory.OTHER, "Old switch")).dispose(condemned(LocalDate.of(1999, 1, 1)), TODAY);
	}

	@Test
	void aDisposalNeedsTheDayTheMethodAndTheReason() {
		Asset asset = registered(details());

		for (AssetDisposal incomplete : List.of(new AssetDisposal(null, DisposalMethod.SOLD, "Auctioned", null),
				new AssetDisposal(TODAY, null, "Auctioned", null),
				new AssetDisposal(TODAY, DisposalMethod.SOLD, "   ", null))) {
			assertThatThrownBy(() -> asset.dispose(incomplete, TODAY)).isInstanceOf(IllegalArgumentException.class);
		}
		assertThat(asset.getStatus()).isEqualTo(AssetStatus.IN_USE);
	}

	@Test
	void nothingMoreIsDoneToAnAssetThatHasLeft() {
		Asset asset = registered(details());
		asset.dispose(condemned(TODAY), TODAY);

		assertRefused(asset::requireOpen, "asset.disposed");
		assertRefused(() -> asset.dispose(condemned(TODAY), TODAY), "asset.disposed");
		assertRefused(() -> asset.withdraw("A mistake after all"), "asset.disposed");
		assertRefused(() -> asset.changeDetails(details(), TODAY), "asset.disposed");
		assertRefused(() -> asset.changeStatus(AssetStatus.IN_USE, false), "asset.disposed");
		assertRefused(() -> asset.changeCondition(AssetCondition.POOR), "asset.disposed");
		assertRefused(() -> asset.moveTo(UUID.randomUUID()), "asset.disposed");
		assertRefused(asset::handedOut, "asset.disposed");
		assertRefused(asset::takenBack, "asset.disposed");
		assertThat(asset.getStatus()).isEqualTo(AssetStatus.DISPOSED);
	}

	@Test
	void anEntryMadeByMistakeIsNotMovedGivenOutOrDisposedOf() {
		Asset asset = registered(details());
		asset.withdraw("Entered twice");

		assertRefused(() -> asset.changeStatus(AssetStatus.IN_STORE, false), "asset.withdrawn");
		assertRefused(() -> asset.changeCondition(AssetCondition.POOR), "asset.withdrawn");
		assertRefused(() -> asset.moveTo(UUID.randomUUID()), "asset.withdrawn");
		assertRefused(asset::handedOut, "asset.withdrawn");
		assertRefused(() -> asset.dispose(condemned(TODAY), TODAY), "asset.withdrawn");
	}

	@Test
	void everyWayOfLeavingHasAName() {
		for (DisposalMethod method : DisposalMethod.values()) {
			assertThat(method.label()).isNotBlank();
		}
		for (AssetStatus status : AssetStatus.values()) {
			assertThat(status.isOpen()).isEqualTo(status != AssetStatus.DISPOSED && status != AssetStatus.WITHDRAWN);
		}
	}

	// --- following a journey -----------------------------------------------------------------

	private static final UUID POLONNARUWA = UUID.randomUUID();

	@Test
	void anAssetThatLeftIsOnItsWayUntilItArrives() {
		Asset asset = registered(details());
		assertThat(asset.getAway()).isNull();

		assertThat(asset.leftFor("  Polonnaruwa Rehabilitation Centre ", " TR-2026-0015 ")).isTrue();

		assertThat(asset.getAway()).isEqualTo(
				new AssetAway(AssetAway.State.IN_TRANSIT, "Polonnaruwa Rehabilitation Centre", "TR-2026-0015"));
		assertThat(asset.getAway().inWords())
			.isEqualTo("on its way to Polonnaruwa Rehabilitation Centre with TR-2026-0015");
		// Where it is kept does not change until it is there.
		assertThat(asset.getLocationId()).isEqualTo(HEAD_OFFICE);

		assertThat(asset.arrivedAt(POLONNARUWA)).isTrue();

		assertThat(asset.getAway()).isNull();
		assertThat(asset.getLocationId()).isEqualTo(POLONNARUWA);
	}

	@Test
	void anAssetAtAnOutsidePlaceKeepsTheLocationItBelongsTo() {
		Asset asset = registered(details());
		asset.leftFor("ABC Computers, Colombo 03", "TR-2026-0015");

		assertThat(asset.arrivedOutside("ABC Computers, Colombo 03", "TR-2026-0015")).isTrue();

		assertThat(asset.getAway())
			.isEqualTo(new AssetAway(AssetAway.State.OUTSIDE, "ABC Computers, Colombo 03", "TR-2026-0015"));
		assertThat(asset.getAway().inWords()).isEqualTo("at ABC Computers, Colombo 03 with TR-2026-0015");
		assertThat(asset.getLocationId()).isEqualTo(HEAD_OFFICE);

		// The way back is another journey, and ends where the asset is kept.
		asset.leftFor("Head Office", "TR-2026-0016");
		assertThat(asset.getAway().reference()).isEqualTo("TR-2026-0016");
		asset.arrivedAt(HEAD_OFFICE);
		assertThat(asset.getAway()).isNull();
	}

	@Test
	void aJourneyNeedsItsPlaceAndTheRecordThatSaysSo() {
		Asset asset = registered(details());

		assertThatThrownBy(() -> asset.leftFor(" ", "TR-2026-0015")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> asset.arrivedOutside("ABC Computers", null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> asset.arrivedAt(null)).isInstanceOf(IllegalArgumentException.class);
		assertThat(asset.getAway()).isNull();
	}

	@Test
	void aJourneyEnteredByMistakeNoLongerKeepsTheAssetAway() {
		Asset asset = registered(details());
		asset.leftFor("Polonnaruwa Rehabilitation Centre", "TR-2026-0015");

		// Another journey being a mistake says nothing about this one.
		assertThat(asset.journeyWithdrawn("TR-2026-0099")).isTrue();
		assertThat(asset.getAway()).isNotNull();

		assertThat(asset.journeyWithdrawn("TR-2026-0015")).isTrue();
		assertThat(asset.getAway()).isNull();
		assertThat(asset.getLocationId()).isEqualTo(HEAD_OFFICE);
	}

	@Test
	void theWordOfWhoeverKeepsTheRegisterEndsBeingAway() {
		Asset asset = registered(details());
		asset.arrivedOutside("ABC Computers", "TR-2026-0015");

		// Even when it is said to be exactly where it is kept: it is back.
		assertThat(asset.moveTo(HEAD_OFFICE)).isTrue();

		assertThat(asset.getAway()).isNull();
		assertThat(asset.moveTo(HEAD_OFFICE)).isFalse();
	}

	@Test
	void anAssetThatHasLeftForGoodOrWasAMistakeIsNotAwayAndFollowsNothing() {
		Asset disposed = registered(details());
		disposed.leftFor("ABC Computers", "TR-2026-0015");
		disposed.dispose(condemned(TODAY), TODAY);
		Asset mistake = registered(details());
		mistake.arrivedOutside("ABC Computers", "TR-2026-0015");
		mistake.withdraw("Entered twice");

		for (Asset closed : List.of(disposed, mistake)) {
			assertThat(closed.getAway()).isNull();
			assertThat(closed.leftFor("Polonnaruwa", "TR-2026-0020")).isFalse();
			assertThat(closed.arrivedAt(POLONNARUWA)).isFalse();
			assertThat(closed.arrivedOutside("ABC Computers", "TR-2026-0020")).isFalse();
			assertThat(closed.journeyWithdrawn("TR-2026-0015")).isFalse();
			assertThat(closed.getAway()).isNull();
			assertThat(closed.getLocationId()).isEqualTo(HEAD_OFFICE);
		}
	}

	// --- numbers -----------------------------------------------------------------------------

	@Test
	void assetNumbersAreAtLeastFourDigitsLong() {
		assertThat(AssetNumbers.format(1)).isEqualTo("AST-0001");
		assertThat(AssetNumbers.format(42)).isEqualTo("AST-0042");
		assertThat(AssetNumbers.format(12345)).isEqualTo("AST-12345");
	}

}
