package com.civicdesk.procurement;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.civicdesk.shared.error.DomainException;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What a procurement request must say, which stage can follow which and what has to be said to
 * get there, what a quotation must say and what recommending and withdrawing do to it, and who
 * may see a request and work on it.
 */
class ProcurementRequestTest {

	private static final UUID INSTITUTION = UUID.randomUUID();

	private static final UUID REQUESTER = UUID.randomUUID();

	private static final UUID IT_DEPARTMENT = UUID.randomUUID();

	private static final UUID FINANCE_DEPARTMENT = UUID.randomUUID();

	private static final UUID CASE = UUID.randomUUID();

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);

	private static final Instant NOW = Instant.parse("2026-12-24T04:30:00Z");

	private static final ProcurementRequest.Names NAMES = new ProcurementRequest.Names(
			(id) -> id.equals(IT_DEPARTMENT) ? "IT Division" : "Finance Division", (id) -> "IT-2026-0042",
			(id) -> "AST-0042");

	private static ProcurementDetails details(String title, UUID departmentId, LocalDate neededBy, UUID caseId) {
		return new ProcurementDetails(ProcurementKind.EQUIPMENT, title,
				"The power supply of the core switch failed and cannot be repaired.", departmentId, neededBy, caseId,
				null);
	}

	private static ProcurementRequest draft() {
		return ProcurementRequest.draft("PR-2026-0001", details("Replacement power supply", IT_DEPARTMENT, null, null),
				REQUESTER, TODAY);
	}

	private static ProcurementRequest submitted() {
		ProcurementRequest request = draft();
		request.moveTo(ProcurementStatus.SUBMITTED, null, 1, NOW);
		return request;
	}

	private static QuotationDetails offer(String supplier, String amount) {
		return new QuotationDetails(supplier, null, TODAY.minusDays(2), new BigDecimal(amount), null, null);
	}

	private static ProcurementQuotation quotation(String supplier, String amount) {
		return ProcurementQuotation.add(UUID.randomUUID(), offer(supplier, amount), REQUESTER, TODAY);
	}

	private static InstitutionAccess member(UUID membershipId, UUID departmentId, String... permissions) {
		return new InstitutionAccess(INSTITUTION, membershipId, departmentId, null, Set.of(), Set.of(permissions));
	}

	private static void refused(ThrowingCallable attempt, String code) {
		assertThatThrownBy(attempt).isInstanceOfSatisfying(DomainException.class,
				(ex) -> assertThat(ex.code()).isEqualTo(code));
	}

	// --- what a request says ----------------------------------------------------------------

	@Test
	void aNewRequestIsADraftThatHasNotBeenHandedIn() {
		ProcurementRequest request = ProcurementRequest.draft("PR-2026-0001",
				details("  Replacement power supply  ", IT_DEPARTMENT, TODAY, CASE), REQUESTER, TODAY);

		assertThat(request.getStatus()).isEqualTo(ProcurementStatus.DRAFT);
		assertThat(request.getTitle()).isEqualTo("Replacement power supply");
		assertThat(request.getRequestedBy()).isEqualTo(REQUESTER);
		assertThat(request.getNeededBy()).isEqualTo(TODAY);
		assertThat(request.getCaseId()).isEqualTo(CASE);
		assertThat(request.wasSubmitted()).isFalse();
		assertThat(request.getCancelledReason()).isNull();
		assertThat(request.described()).isEqualTo("PR-2026-0001: Replacement power supply");
	}

	@Test
	void aRequestSaysWhatKindWhyAndForWhom() {
		assertThatIllegalArgumentException().isThrownBy(() -> ProcurementRequest.draft("PR-2026-0001",
				details(" ", IT_DEPARTMENT, null, null), REQUESTER, TODAY));
		assertThatIllegalArgumentException().isThrownBy(() -> ProcurementRequest.draft("PR-2026-0001",
				details("Replacement power supply", null, null, null), REQUESTER, TODAY));
		assertThatIllegalArgumentException()
			.isThrownBy(() -> ProcurementRequest.draft("PR-2026-0001", new ProcurementDetails(ProcurementKind.OTHER,
					"Replacement power supply", " ", IT_DEPARTMENT, null, null, null), REQUESTER, TODAY));
		assertThatIllegalArgumentException().isThrownBy(() -> ProcurementRequest.draft("PR-2026-0001",
				details("Replacement power supply", IT_DEPARTMENT, null, null), null, TODAY));
	}

	@Test
	void somethingCannotBeNeededByADayThatHasPassedButALateDraftCanStillBeChanged() {
		refused(() -> ProcurementRequest.draft("PR-2026-0001",
				details("Replacement power supply", IT_DEPARTMENT, TODAY.minusDays(1), null), REQUESTER, TODAY),
				"procurement.needed-by-in-past");

		ProcurementRequest request = ProcurementRequest.draft("PR-2026-0001",
				details("Replacement power supply", IT_DEPARTMENT, TODAY, null), REQUESTER, TODAY);
		LocalDate later = TODAY.plusDays(10);
		// The day stays as it was, so it is not checked again, though it has passed by now.
		assertThat(request.changeDetails(details("Two replacement power supplies", IT_DEPARTMENT, TODAY, null), later,
				NAMES))
			.containsExactly("Title: Replacement power supply → Two replacement power supplies");
		refused(() -> request.changeDetails(details("Two replacement power supplies", IT_DEPARTMENT,
				TODAY.plusDays(1), null), later, NAMES), "procurement.needed-by-in-past");
	}

	@Test
	void changingADraftReportsWhatChangedInWords() {
		ProcurementRequest request = draft();

		List<String> changes = request.changeDetails(new ProcurementDetails(ProcurementKind.REPAIR_SERVICE,
				"Replacement power supply", "The supplier can repair it after all.", FINANCE_DEPARTMENT,
				TODAY.plusDays(30), CASE, UUID.randomUUID()), TODAY, NAMES);

		assertThat(changes).containsExactly("Kind: Equipment → Repair service", "Justification changed",
				"Department: IT Division → Finance Division", "Needed by: (none) → 2027-01-23",
				"Case: (none) → IT-2026-0042", "Asset: (none) → AST-0042");
		// The same again changes nothing.
		assertThat(request.changeDetails(new ProcurementDetails(ProcurementKind.REPAIR_SERVICE,
				"Replacement power supply", "The supplier can repair it after all.", FINANCE_DEPARTMENT,
				TODAY.plusDays(30), request.getCaseId(), request.getAssetId()), TODAY, NAMES))
			.isEmpty();
	}

	// --- stages -----------------------------------------------------------------------------

	@Test
	void handingInNeedsAtLeastOneItemAndFixesWhatTheRequestSays() {
		ProcurementRequest request = draft();

		refused(() -> request.moveTo(ProcurementStatus.SUBMITTED, null, 0, NOW), "procurement.items-required");
		assertThat(request.getStatus()).isEqualTo(ProcurementStatus.DRAFT);

		assertThat(request.moveTo(ProcurementStatus.SUBMITTED, null, 2, NOW)).isEqualTo(ProcurementStatus.DRAFT);
		assertThat(request.getStatus()).isEqualTo(ProcurementStatus.SUBMITTED);
		assertThat(request.getSubmittedAt()).isEqualTo(NOW);
		assertThat(request.wasSubmitted()).isTrue();
		refused(() -> request.changeDetails(details("Something else", IT_DEPARTMENT, null, null), TODAY, NAMES),
				"procurement.not-draft");
		refused(request::requireDraft, "procurement.not-draft");
		// Quotations can still be worked on: the request is not over.
		request.requireOpen();
	}

	@Test
	void sendingBackNeedsAReasonAndMakesItADraftAgain() {
		ProcurementRequest request = submitted();

		refused(() -> request.moveTo(ProcurementStatus.DRAFT, " ", 1, NOW), "procurement.note-required");

		assertThat(request.moveTo(ProcurementStatus.DRAFT, "The quantity is wrong.", 1, NOW))
			.isEqualTo(ProcurementStatus.SUBMITTED);
		assertThat(request.getStatus()).isEqualTo(ProcurementStatus.DRAFT);
		assertThat(request.wasSubmitted()).isFalse();
		assertThat(request.changeDetails(details("Two replacement power supplies", IT_DEPARTMENT, null, null), TODAY,
				NAMES))
			.hasSize(1);
	}

	@Test
	void cancellingNeedsAReasonAndIsFinal() {
		ProcurementRequest fromDraft = draft();
		refused(() -> fromDraft.moveTo(ProcurementStatus.CANCELLED, null, 0, NOW), "procurement.note-required");
		fromDraft.moveTo(ProcurementStatus.CANCELLED, "  Entered twice  ", 0, NOW);
		assertThat(fromDraft.getStatus()).isEqualTo(ProcurementStatus.CANCELLED);
		assertThat(fromDraft.getCancelledReason()).isEqualTo("Entered twice");
		// It was never handed in, and still says so.
		assertThat(fromDraft.wasSubmitted()).isFalse();

		ProcurementRequest handedIn = submitted();
		handedIn.moveTo(ProcurementStatus.CANCELLED, "No longer needed", 1, NOW);
		assertThat(handedIn.wasSubmitted()).isTrue();

		for (ProcurementStatus to : ProcurementStatus.values()) {
			refused(() -> handedIn.moveTo(to, "Again", 1, NOW), "procurement.invalid-status-transition");
		}
		refused(handedIn::requireOpen, "procurement.cancelled");
		refused(handedIn::requireDraft, "procurement.cancelled");
	}

	@Test
	void aRequestCannotBeMovedToTheStageItIsAt() {
		refused(() -> draft().moveTo(ProcurementStatus.DRAFT, "Why", 1, NOW), "procurement.invalid-status-transition");
		refused(() -> submitted().moveTo(ProcurementStatus.SUBMITTED, null, 1, NOW),
				"procurement.invalid-status-transition");
		assertThat(ProcurementStatus.CANCELLED.next()).isEmpty();
	}

	// --- items ------------------------------------------------------------------------------

	@Test
	void aRequestIsOpenUntilItIsClosedRejectedOrCancelledAndWaitsForADecisionOnceHandedIn() {
		assertThat(ProcurementStatus.open()).containsExactlyInAnyOrder(ProcurementStatus.DRAFT,
				ProcurementStatus.SUBMITTED, ProcurementStatus.DEPARTMENT_APPROVED, ProcurementStatus.APPROVED,
				ProcurementStatus.ORDERED, ProcurementStatus.RECEIVED);
		assertThat(ProcurementStatus.awaitingDecision()).containsExactlyInAnyOrder(ProcurementStatus.SUBMITTED,
				ProcurementStatus.DEPARTMENT_APPROVED);
		for (ProcurementStatus status : ProcurementStatus.values()) {
			assertThat(ProcurementStatus.open().contains(status)).isEqualTo(!status.isFinal());
			assertThat(ProcurementStatus.awaitingDecision().contains(status)).isEqualTo(status.awaitsDecision());
		}
	}

	@Test
	void anItemSaysWhatHowManyAndWhatOneCosts() {
		ItemLine line = new ItemLine("  Power supply PWR-C2-640WAC  ", 2, new BigDecimal("6250.5"));

		assertThat(line.description()).isEqualTo("Power supply PWR-C2-640WAC");
		assertThat(line.estimatedUnitPrice()).isEqualTo(new BigDecimal("6250.50"));
		assertThat(line.total()).isEqualByComparingTo("12501.00");

		assertThatIllegalArgumentException().isThrownBy(() -> new ItemLine(" ", 1, BigDecimal.ONE));
		assertThatIllegalArgumentException().isThrownBy(() -> new ItemLine("Fan", 0, BigDecimal.ONE));
		assertThatIllegalArgumentException().isThrownBy(() -> new ItemLine("Fan", 1, new BigDecimal("-1")));
		assertThatIllegalArgumentException().isThrownBy(() -> new ItemLine("Fan", 1, null));
		// Something that costs nothing can still be asked for.
		assertThat(new ItemLine("Free licence", 5, BigDecimal.ZERO).total()).isEqualByComparingTo("0");

		ProcurementItem item = ProcurementItem.of(UUID.randomUUID(), 1, line);
		assertThat(item.says(new ItemLine("Power supply PWR-C2-640WAC", 2, new BigDecimal("6250.50")))).isTrue();
		assertThat(item.says(new ItemLine("Power supply PWR-C2-640WAC", 3, new BigDecimal("6250.50")))).isFalse();
		assertThat(item.total()).isEqualByComparingTo("12501.00");
	}

	// --- quotations -------------------------------------------------------------------------

	@Test
	void aQuotationSaysWhoOfferedWhenAndForHowMuch() {
		ProcurementQuotation quotation = ProcurementQuotation.add(UUID.randomUUID(), new QuotationDetails(
				"  Lanka Computers  ", " Q-118 ", TODAY.minusDays(2), new BigDecimal("12500"), TODAY.plusDays(28), " "),
				REQUESTER, TODAY);

		assertThat(quotation.getSupplier()).isEqualTo("Lanka Computers");
		assertThat(quotation.getAmount()).isEqualTo(new BigDecimal("12500.00"));
		assertThat(quotation.getNote()).isNull();
		assertThat(quotation.described()).isEqualTo("Lanka Computers, Rs 12,500.00 (ref Q-118)");
		assertThat(quotation("Metro IT", "980.5").described()).isEqualTo("Metro IT, Rs 980.50");
		assertThat(quotation.isExpired(TODAY.plusDays(28))).isFalse();
		assertThat(quotation.isExpired(TODAY.plusDays(29))).isTrue();
		assertThat(quotation("Metro IT", "980.5").isExpired(TODAY.plusYears(5))).isFalse();

		refused(() -> ProcurementQuotation.add(UUID.randomUUID(), new QuotationDetails("Lanka Computers", null,
				TODAY.plusDays(1), BigDecimal.TEN, null, null), REQUESTER, TODAY),
				"procurement.quotation-date-in-future");
		refused(() -> ProcurementQuotation.add(UUID.randomUUID(), new QuotationDetails("Lanka Computers", null,
				TODAY.minusDays(2), BigDecimal.TEN, TODAY.minusDays(3), null), REQUESTER, TODAY),
				"procurement.quotation-validity-before-date");
		assertThatIllegalArgumentException().isThrownBy(() -> quotation("Lanka Computers", "0"));
		assertThatIllegalArgumentException().isThrownBy(() -> quotation(" ", "10"));
	}

	@Test
	void correctingAQuotationReportsWhatChanged() {
		ProcurementQuotation quotation = quotation("Lanka Computers", "12500");

		assertThat(quotation.change(new QuotationDetails("Lanka Computers (Pvt) Ltd", "Q-118", TODAY.minusDays(2),
				new BigDecimal("11900"), TODAY.plusDays(30), "Includes delivery."), TODAY))
			.containsExactly("Supplier: Lanka Computers → Lanka Computers (Pvt) Ltd",
					"Supplier's reference: (none) → Q-118", "Amount: Rs 12,500.00 → Rs 11,900.00",
					"Valid until: (none) → 2027-01-23", "Note added");
		// The same again, written differently, changes nothing.
		assertThat(quotation.change(new QuotationDetails(" Lanka Computers (Pvt) Ltd ", "Q-118", TODAY.minusDays(2),
				new BigDecimal("11900.0"), TODAY.plusDays(30), "Includes delivery."), TODAY))
			.isEmpty();
	}

	@Test
	void theCheapestIsWhicheverNoOtherUndercutsAndEqualOffersShareIt() {
		ProcurementQuotation dear = quotation("Lanka Computers", "12500");
		ProcurementQuotation cheap = quotation("Metro IT", "11900");
		ProcurementQuotation asCheap = quotation("Kandy Systems", "11900.00");
		List<ProcurementQuotation> all = List.of(dear, cheap, asCheap);

		assertThat(ProcurementService.isCheapest(dear, all)).isFalse();
		assertThat(ProcurementService.isCheapest(cheap, all)).isTrue();
		assertThat(ProcurementService.isCheapest(asCheap, all)).isTrue();
		assertThat(ProcurementService.isCheapest(dear, List.of(dear))).isTrue();
	}

	@Test
	void recommendingTwiceTheSameWayChangesNothingAndWithdrawingTakesTheMarkOff() {
		ProcurementQuotation quotation = quotation("Lanka Computers", "12500");

		assertThat(quotation.recommend("  Delivers within a week.  ")).isTrue();
		assertThat(quotation.isRecommended()).isTrue();
		assertThat(quotation.getRecommendedReason()).isEqualTo("Delivers within a week.");
		assertThat(quotation.recommend("Delivers within a week.")).isFalse();
		assertThat(quotation.recommend(null)).isTrue();
		assertThat(quotation.getRecommendedReason()).isNull();

		quotation.withdraw(" Entered for the wrong request ", REQUESTER, NOW);
		assertThat(quotation.isWithdrawn()).isTrue();
		assertThat(quotation.isRecommended()).isFalse();
		assertThat(quotation.getWithdrawnReason()).isEqualTo("Entered for the wrong request");
		refused(() -> quotation.recommend(null), "procurement.quotation-withdrawn");
		refused(() -> quotation.change(offer("Lanka Computers", "1"), TODAY), "procurement.quotation-withdrawn");
		refused(() -> quotation.withdraw("Again", REQUESTER, NOW), "procurement.quotation-withdrawn");
		assertThatIllegalArgumentException()
			.isThrownBy(() -> quotation("Metro IT", "10").withdraw(" ", REQUESTER, NOW));
	}

	// --- who sees a request and who works on it ---------------------------------------------

	@Test
	void whoeverWroteARequestSeesItAndWorksOnIt() {
		InstitutionAccess writer = member(REQUESTER, null, Authorities.INSTITUTION_PROCUREMENT_REQUEST);

		assertThat(ProcurementVisibility.canSee(writer, draft())).isTrue();
		assertThat(ProcurementVisibility.canWorkOn(writer, draft())).isTrue();
	}

	@Test
	void someoneElseWhoWritesRequestsDoesNotSeeItEvenFromTheSameDepartment() {
		InstitutionAccess colleague = member(UUID.randomUUID(), IT_DEPARTMENT,
				Authorities.INSTITUTION_PROCUREMENT_REQUEST);

		assertThat(ProcurementVisibility.canSee(colleague, draft())).isFalse();
		assertThat(ProcurementVisibility.canWorkOn(colleague, draft())).isFalse();
	}

	@Test
	void aDepartmentManagerSeesTheRequestsOfTheirDepartmentButChangesOnlyTheirOwn() {
		InstitutionAccess manager = member(UUID.randomUUID(), IT_DEPARTMENT,
				Authorities.INSTITUTION_PROCUREMENT_REQUEST, Authorities.INSTITUTION_PROCUREMENT_VIEW_DEPARTMENT);
		InstitutionAccess ofAnotherDepartment = member(UUID.randomUUID(), FINANCE_DEPARTMENT,
				Authorities.INSTITUTION_PROCUREMENT_REQUEST, Authorities.INSTITUTION_PROCUREMENT_VIEW_DEPARTMENT);
		InstitutionAccess placedNowhere = member(UUID.randomUUID(), null,
				Authorities.INSTITUTION_PROCUREMENT_REQUEST, Authorities.INSTITUTION_PROCUREMENT_VIEW_DEPARTMENT);

		assertThat(ProcurementVisibility.canSee(manager, draft())).isTrue();
		assertThat(ProcurementVisibility.canWorkOn(manager, draft())).isFalse();
		assertThat(ProcurementVisibility.canSee(ofAnotherDepartment, draft())).isFalse();
		assertThat(ProcurementVisibility.canSee(placedNowhere, draft())).isFalse();
	}

	@Test
	void thoseWhoLookAfterProcurementSeeEveryRequestAndWorkOnAny() {
		InstitutionAccess officer = member(UUID.randomUUID(), null, Authorities.INSTITUTION_PROCUREMENT_MANAGE);

		assertThat(ProcurementVisibility.canSee(officer, draft())).isTrue();
		assertThat(ProcurementVisibility.canWorkOn(officer, draft())).isTrue();
	}

	@Test
	void havingWrittenARequestOnceIsNotEnoughWithoutThePermissionToday() {
		// Someone who wrote a request as a Department Manager and is ordinary staff now.
		InstitutionAccess formerWriter = member(REQUESTER, IT_DEPARTMENT);

		assertThat(ProcurementVisibility.canSee(formerWriter, draft())).isFalse();
		assertThat(ProcurementVisibility.canWorkOn(formerWriter, draft())).isFalse();
	}

}
