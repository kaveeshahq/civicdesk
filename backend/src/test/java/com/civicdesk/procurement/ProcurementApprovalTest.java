package com.civicdesk.procurement;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import com.civicdesk.accesscontrol.InstitutionRole;
import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.shared.error.DomainException;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The way of a procurement request after it is handed in: the two steps of approval and who
 * may take each, that nobody decides what they asked for themselves, rejecting and sending
 * back, ordering, receiving and closing, and what each stage still allows.
 */
class ProcurementApprovalTest {

	private static final UUID INSTITUTION = UUID.randomUUID();

	private static final UUID OFFICER = UUID.randomUUID();

	private static final UUID MANAGER = UUID.randomUUID();

	private static final UUID DEPUTY = UUID.randomUUID();

	private static final UUID ADMINISTRATOR = UUID.randomUUID();

	private static final UUID ADMINISTRATION = UUID.randomUUID();

	private static final UUID FINANCE = UUID.randomUUID();

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);

	private static final Instant NOW = Instant.parse("2026-12-24T04:30:00Z");

	private static ProcurementRequest draftBy(UUID requester, UUID departmentId) {
		return ProcurementRequest.draft("PR-2026-0001", new ProcurementDetails(ProcurementKind.EQUIPMENT,
				"Replacement printer", "The old printer keeps jamming.", departmentId, null, null, null), requester,
				TODAY);
	}

	private static ProcurementRequest submitted() {
		return submittedBy(OFFICER, ADMINISTRATION);
	}

	private static ProcurementRequest submittedBy(UUID requester, UUID departmentId) {
		ProcurementRequest request = draftBy(requester, departmentId);
		request.moveTo(ProcurementStatus.SUBMITTED, null, 1, NOW);
		return request;
	}

	private static ProcurementRequest departmentApproved() {
		ProcurementRequest request = submitted();
		request.approveForDepartment(MANAGER, null, NOW);
		return request;
	}

	private static ProcurementRequest approved() {
		ProcurementRequest request = departmentApproved();
		request.approve(ADMINISTRATOR, null, quotation("82000"), NOW);
		return request;
	}

	private static ProcurementRequest ordered() {
		ProcurementRequest request = approved();
		request.order("PO/2026/118", TODAY.minusDays(3), null, TODAY);
		return request;
	}

	private static ProcurementRequest received() {
		ProcurementRequest request = ordered();
		request.receive(TODAY.minusDays(1), null, TODAY);
		return request;
	}

	private static ProcurementQuotation quotation(String amount) {
		return ProcurementQuotation.add(UUID.randomUUID(), new QuotationDetails("Lanka Computers", "Q-118",
				TODAY.minusDays(3), new BigDecimal(amount), null, null), OFFICER, TODAY);
	}

	private static InstitutionAccess member(UUID membershipId, UUID departmentId, String... permissions) {
		return new InstitutionAccess(INSTITUTION, membershipId, departmentId, null, Set.of(), Set.of(permissions));
	}

	private static InstitutionAccess departmentManager(UUID membershipId, UUID departmentId) {
		return member(membershipId, departmentId, Authorities.INSTITUTION_PROCUREMENT_REQUEST,
				Authorities.INSTITUTION_PROCUREMENT_VIEW_DEPARTMENT,
				Authorities.INSTITUTION_PROCUREMENT_APPROVE_DEPARTMENT);
	}

	private static InstitutionAccess administrator(UUID membershipId) {
		return member(membershipId, null, Authorities.INSTITUTION_PROCUREMENT_REQUEST,
				Authorities.INSTITUTION_PROCUREMENT_MANAGE, Authorities.INSTITUTION_PROCUREMENT_APPROVE);
	}

	private static void refused(ThrowingCallable attempt, String code) {
		assertThatThrownBy(attempt).isInstanceOfSatisfying(DomainException.class,
				(ex) -> assertThat(ex.code()).isEqualTo(code));
	}

	/** A member directory that knows only who is placed in which department. */
	private static final class Departments implements MemberDirectory {

		private final Map<UUID, List<MemberRef>> placed = new HashMap<>();

		private final List<MemberRef> administrators = new ArrayList<>();

		Departments with(UUID departmentId, UUID membershipId, String... permissions) {
			this.placed.merge(departmentId,
					List.of(new MemberRef(membershipId, UUID.randomUUID(), "Somebody", true, Set.of(permissions))),
					(before, added) -> Stream.concat(before.stream(), added.stream()).toList());
			return this;
		}

		@Override
		public Optional<MemberRef> find(UUID membershipId) {
			return Optional.empty();
		}

		@Override
		public Map<UUID, MemberRef> findByIds(Collection<UUID> membershipIds) {
			return Map.of();
		}

		@Override
		public List<MemberRef> findActiveInDepartment(UUID departmentId) {
			return this.placed.getOrDefault(departmentId, List.of());
		}

		/** Those placed nowhere: the institution's administrators. */
		Departments withAdministrator(UUID membershipId) {
			this.administrators.add(new MemberRef(membershipId, UUID.randomUUID(), "An administrator", true,
					Set.of(Authorities.INSTITUTION_PROCUREMENT_APPROVE)));
			return this;
		}

		@Override
		public List<MemberRef> findActiveHolding(String permission) {
			return Stream.concat(this.administrators.stream(), this.placed.values().stream().flatMap(List::stream))
				.filter((member) -> member.may(permission))
				.toList();
		}

		@Override
		public List<MemberRef> findActiveWithRole(InstitutionRole... roles) {
			return List.of();
		}

	}

	/** Administration has one manager who may approve for it, and somebody who may not. */
	private static Departments oneManager() {
		return new Departments()
			.with(ADMINISTRATION, MANAGER, Authorities.INSTITUTION_PROCUREMENT_APPROVE_DEPARTMENT)
			.with(ADMINISTRATION, UUID.randomUUID(), Authorities.INSTITUTION_CASE_REPORT);
	}

	// --- the two steps ----------------------------------------------------------------------

	@Test
	void aRequestIsApprovedInTwoStepsAndKeepsTheAmountItWasApprovedOn() {
		ProcurementRequest request = submitted();

		request.approveForDepartment(MANAGER, "  We print 400 pages a day.  ", NOW);
		assertThat(request.getStatus()).isEqualTo(ProcurementStatus.DEPARTMENT_APPROVED);
		assertThat(request.getDepartmentApprovedBy()).isEqualTo(MANAGER);
		assertThat(request.getDepartmentApprovedAt()).isEqualTo(NOW);
		assertThat(request.getDepartmentApprovalNote()).isEqualTo("We print 400 pages a day.");
		assertThat(request.getApprovedAt()).isNull();

		ProcurementQuotation chosen = quotation("82000.5");
		request.approve(ADMINISTRATOR, " ", chosen, NOW);
		assertThat(request.getStatus()).isEqualTo(ProcurementStatus.APPROVED);
		assertThat(request.getApprovedBy()).isEqualTo(ADMINISTRATOR);
		assertThat(request.getApprovalNote()).isNull();
		assertThat(request.getApprovedAmount()).isEqualByComparingTo("82000.50");
		assertThat(request.getStatus().isApproved()).isTrue();
		assertThat(request.getStatus().awaitsDecision()).isFalse();
	}

	@Test
	void theStepsAreTakenInOrderAndOnlyOnce() {
		refused(() -> draftBy(OFFICER, ADMINISTRATION).approveForDepartment(MANAGER, null, NOW),
				"procurement.invalid-status-transition");
		refused(() -> submitted().approve(ADMINISTRATOR, null, quotation("82000"), NOW),
				"procurement.invalid-status-transition");
		refused(() -> departmentApproved().approveForDepartment(DEPUTY, null, NOW),
				"procurement.invalid-status-transition");
		refused(() -> approved().approve(ADMINISTRATOR, null, quotation("82000"), NOW),
				"procurement.invalid-status-transition");
		refused(() -> approved().reject(ADMINISTRATOR, "Too late", NOW), "procurement.invalid-status-transition");
		// The stages that carry more than a note are not reached by a bare move.
		for (ProcurementStatus to : List.of(ProcurementStatus.DEPARTMENT_APPROVED, ProcurementStatus.REJECTED)) {
			assertThatIllegalArgumentException().isThrownBy(() -> submitted().moveTo(to, "Why not", 1, NOW));
		}
		assertThatIllegalArgumentException()
			.isThrownBy(() -> approved().moveTo(ProcurementStatus.ORDERED, "Why not", 1, NOW));
	}

	@Test
	void nobodyDecidesARequestTheyAskedForThemselves() {
		ProcurementRequest first = submittedBy(MANAGER, ADMINISTRATION);
		refused(() -> first.approveForDepartment(MANAGER, null, NOW), "procurement.own-request");
		refused(() -> first.reject(MANAGER, "Changed my mind", NOW), "procurement.own-request");
		assertThat(first.getStatus()).isEqualTo(ProcurementStatus.SUBMITTED);

		ProcurementRequest second = submittedBy(ADMINISTRATOR, FINANCE);
		second.approveForDepartment(DEPUTY, null, NOW);
		refused(() -> second.approve(ADMINISTRATOR, null, quotation("82000"), NOW), "procurement.own-request");
		refused(() -> second.reject(ADMINISTRATOR, "Changed my mind", NOW), "procurement.own-request");
		assertThat(second.getStatus()).isEqualTo(ProcurementStatus.DEPARTMENT_APPROVED);
		assertThat(second.getApprovedBy()).isNull();
	}

	// --- rejecting and sending back ---------------------------------------------------------

	@Test
	void rejectingNeedsAReasonAndIsFinal() {
		ProcurementRequest atFirstStep = submitted();
		refused(() -> atFirstStep.reject(MANAGER, "  ", NOW), "procurement.note-required");
		assertThat(atFirstStep.reject(MANAGER, "  It can be repaired.  ", NOW)).isEqualTo(ProcurementStatus.SUBMITTED);
		assertThat(atFirstStep.getStatus()).isEqualTo(ProcurementStatus.REJECTED);
		assertThat(atFirstStep.getRejectedBy()).isEqualTo(MANAGER);
		assertThat(atFirstStep.getRejectedReason()).isEqualTo("It can be repaired.");

		ProcurementRequest atFinalStep = departmentApproved();
		assertThat(atFinalStep.reject(ADMINISTRATOR, "No money left", NOW))
			.isEqualTo(ProcurementStatus.DEPARTMENT_APPROVED);
		// What the department said stays on record.
		assertThat(atFinalStep.getDepartmentApprovedBy()).isEqualTo(MANAGER);

		assertThat(ProcurementStatus.REJECTED.next()).isEmpty();
		refused(atFinalStep::requireOpen, "procurement.rejected");
		refused(atFinalStep::requireQuotationsOpen, "procurement.rejected");
		refused(atFinalStep::requireDraft, "procurement.rejected");
		refused(() -> atFinalStep.moveTo(ProcurementStatus.DRAFT, "Try again", 1, NOW),
				"procurement.invalid-status-transition");
	}

	@Test
	void aRequestThatIsSentBackLosesItsDepartmentsApproval() {
		ProcurementRequest request = departmentApproved();

		refused(() -> request.moveTo(ProcurementStatus.DRAFT, null, 1, NOW), "procurement.note-required");
		assertThat(request.moveTo(ProcurementStatus.DRAFT, "Add the installation.", 1, NOW))
			.isEqualTo(ProcurementStatus.DEPARTMENT_APPROVED);
		assertThat(request.getStatus()).isEqualTo(ProcurementStatus.DRAFT);
		assertThat(request.getSubmittedAt()).isNull();
		assertThat(request.getDepartmentApprovedBy()).isNull();
		assertThat(request.getDepartmentApprovedAt()).isNull();
		assertThat(request.getDepartmentApprovalNote()).isNull();

		// Handed in again, it starts with the department again.
		request.moveTo(ProcurementStatus.SUBMITTED, null, 1, NOW);
		refused(() -> request.approve(ADMINISTRATOR, null, quotation("82000"), NOW),
				"procurement.invalid-status-transition");
		// Once it has its final approval there is no way back to a draft.
		refused(() -> approved().moveTo(ProcurementStatus.DRAFT, "Start over", 1, NOW),
				"procurement.invalid-status-transition");
	}

	// --- ordering, receiving, closing -------------------------------------------------------

	@Test
	void anApprovedRequestIsOrderedOnADayThatHasComeWithADeliveryThatFollowsIt() {
		refused(() -> departmentApproved().order("PO/2026/118", TODAY, null, TODAY),
				"procurement.invalid-status-transition");
		ProcurementRequest request = approved();
		refused(() -> request.order("PO/2026/118", TODAY.plusDays(1), null, TODAY), "procurement.order-date-in-future");
		refused(() -> request.order("PO/2026/118", TODAY.minusDays(2), TODAY.minusDays(3), TODAY),
				"procurement.expected-before-order");
		assertThatIllegalArgumentException().isThrownBy(() -> request.order(" ", TODAY, null, TODAY));
		assertThat(request.getStatus()).isEqualTo(ProcurementStatus.APPROVED);

		// Delivery on the very day of the order is possible.
		request.order("  PO/2026/118  ", TODAY.minusDays(2), TODAY.minusDays(2), TODAY);
		assertThat(request.getStatus()).isEqualTo(ProcurementStatus.ORDERED);
		assertThat(request.getOrderReference()).isEqualTo("PO/2026/118");
		assertThat(request.getOrderedOn()).isEqualTo(TODAY.minusDays(2));
		assertThat(request.getExpectedOn()).isEqualTo(TODAY.minusDays(2));
	}

	@Test
	void whatWasOrderedArrivesOnOrAfterTheDayOfTheOrderAndIsThenClosedWithANote() {
		refused(() -> approved().receive(TODAY, null, TODAY), "procurement.invalid-status-transition");
		ProcurementRequest request = ordered();
		refused(() -> request.receive(TODAY.plusDays(1), null, TODAY), "procurement.receipt-date-in-future");
		refused(() -> request.receive(TODAY.minusDays(4), null, TODAY), "procurement.receipt-before-order");
		refused(() -> request.moveTo(ProcurementStatus.CLOSED, "Done", 1, NOW),
				"procurement.invalid-status-transition");

		request.receive(TODAY.minusDays(3), "  GRN-0457 ", TODAY);
		assertThat(request.getStatus()).isEqualTo(ProcurementStatus.RECEIVED);
		assertThat(request.getReceivedOn()).isEqualTo(TODAY.minusDays(3));
		assertThat(request.getReceiptReference()).isEqualTo("GRN-0457");

		refused(() -> request.moveTo(ProcurementStatus.CLOSED, " ", 1, NOW), "procurement.note-required");
		assertThat(request.moveTo(ProcurementStatus.CLOSED, " Installed. ", 1, NOW))
			.isEqualTo(ProcurementStatus.RECEIVED);
		assertThat(request.getClosingNote()).isEqualTo("Installed.");
		assertThat(ProcurementStatus.CLOSED.next()).isEmpty();
		refused(request::requireOpen, "procurement.closed");
	}

	@Test
	void aRequestCanBeGivenUpUntilWhatItAsksForHasArrived() {
		for (ProcurementRequest request : List.of(draftBy(OFFICER, ADMINISTRATION), submitted(), departmentApproved(),
				approved(), ordered())) {
			ProcurementStatus from = request.getStatus();
			assertThat(request.moveTo(ProcurementStatus.CANCELLED, "No longer needed", 1, NOW)).isEqualTo(from);
			assertThat(request.getCancelledReason()).isEqualTo("No longer needed");
		}
		refused(() -> received().moveTo(ProcurementStatus.CANCELLED, "Too late", 1, NOW),
				"procurement.invalid-status-transition");
		// A cancelled order still says what was ordered.
		ProcurementRequest cancelled = ordered();
		cancelled.moveTo(ProcurementStatus.CANCELLED, "The supplier cannot deliver", 1, NOW);
		assertThat(cancelled.getOrderReference()).isEqualTo("PO/2026/118");
		assertThat(cancelled.getApprovedAmount()).isEqualByComparingTo("82000");
	}

	@Test
	void theQuotationsAreFixedOnceTheFinalApprovalIsGiven() {
		for (ProcurementRequest open : List.of(draftBy(OFFICER, ADMINISTRATION), submitted(), departmentApproved())) {
			open.requireQuotationsOpen();
		}
		for (ProcurementRequest fixed : List.of(approved(), ordered(), received())) {
			refused(fixed::requireQuotationsOpen, "procurement.quotations-fixed");
			refused(fixed::requireDraft, "procurement.not-draft");
			// Other things can still be done to it.
			fixed.requireOpen();
		}
	}

	@Test
	void everyStageLeadsOnlyWhereItShould() {
		assertThat(ProcurementStatus.DRAFT.next()).containsExactlyInAnyOrder(ProcurementStatus.SUBMITTED,
				ProcurementStatus.CANCELLED);
		assertThat(ProcurementStatus.SUBMITTED.next()).containsExactlyInAnyOrder(ProcurementStatus.DEPARTMENT_APPROVED,
				ProcurementStatus.DRAFT, ProcurementStatus.REJECTED, ProcurementStatus.CANCELLED);
		assertThat(ProcurementStatus.DEPARTMENT_APPROVED.next()).containsExactlyInAnyOrder(ProcurementStatus.APPROVED,
				ProcurementStatus.DRAFT, ProcurementStatus.REJECTED, ProcurementStatus.CANCELLED);
		assertThat(ProcurementStatus.APPROVED.next()).containsExactlyInAnyOrder(ProcurementStatus.ORDERED,
				ProcurementStatus.CANCELLED);
		assertThat(ProcurementStatus.ORDERED.next()).containsExactlyInAnyOrder(ProcurementStatus.RECEIVED,
				ProcurementStatus.CANCELLED);
		assertThat(ProcurementStatus.RECEIVED.next()).containsExactly(ProcurementStatus.CLOSED);
		for (ProcurementStatus status : ProcurementStatus.values()) {
			assertThat(status.isFinal()).as("%s is final", status)
				.isEqualTo(Set.of(ProcurementStatus.CLOSED, ProcurementStatus.REJECTED, ProcurementStatus.CANCELLED)
					.contains(status));
		}
	}

	// --- who may decide ---------------------------------------------------------------------

	@Test
	void theFirstStepBelongsToTheDepartmentTheRequestIsFor() {
		ProcurementDecisions decisions = new ProcurementDecisions(oneManager());
		ProcurementRequest request = submitted();

		decisions.requireMayDecide(departmentManager(MANAGER, ADMINISTRATION), request);
		assertThat(decisions.readerFor(departmentManager(MANAGER, ADMINISTRATION)).mayDecide(request)).isTrue();
		// Not a manager of another department, not one placed nowhere, and not the administrator
		// while the department has somebody of its own.
		refused(() -> decisions.requireMayDecide(departmentManager(DEPUTY, FINANCE), request),
				"procurement.decision-not-allowed");
		refused(() -> decisions.requireMayDecide(departmentManager(DEPUTY, null), request),
				"procurement.decision-not-allowed");
		refused(() -> decisions.requireMayDecide(administrator(ADMINISTRATOR), request),
				"procurement.department-decides-first");
		assertThat(decisions.readerFor(administrator(ADMINISTRATOR)).mayDecide(request)).isFalse();
		// Seeing every request, or looking after procurement, is not deciding.
		refused(() -> decisions.requireMayDecide(member(OFFICER, ADMINISTRATION,
				Authorities.INSTITUTION_PROCUREMENT_REQUEST, Authorities.INSTITUTION_PROCUREMENT_MANAGE), request),
				"procurement.decision-not-allowed");
	}

	@Test
	void whereTheDepartmentHasNobodyElseTheAdministratorTakesItsStep() {
		// Finance has no manager at all.
		ProcurementRequest forFinance = submittedBy(OFFICER, FINANCE);
		new ProcurementDecisions(oneManager()).requireMayDecide(administrator(ADMINISTRATOR), forFinance);

		// Administration's only manager asked for this one herself.
		ProcurementDecisions decisions = new ProcurementDecisions(oneManager());
		ProcurementRequest hers = submittedBy(MANAGER, ADMINISTRATION);
		refused(() -> decisions.requireMayDecide(departmentManager(MANAGER, ADMINISTRATION), hers),
				"procurement.own-request");
		decisions.requireMayDecide(administrator(ADMINISTRATOR), hers);
		assertThat(decisions.readerFor(administrator(ADMINISTRATOR)).mayDecide(hers)).isTrue();

		// With a second manager in the department, the step is that manager's again.
		ProcurementDecisions withDeputy = new ProcurementDecisions(
				oneManager().with(ADMINISTRATION, DEPUTY, Authorities.INSTITUTION_PROCUREMENT_APPROVE_DEPARTMENT));
		withDeputy.requireMayDecide(departmentManager(DEPUTY, ADMINISTRATION), hers);
		refused(() -> withDeputy.requireMayDecide(administrator(ADMINISTRATOR), hers),
				"procurement.department-decides-first");

		// An administrator who asked does not stand in for anybody.
		ProcurementRequest ownForFinance = submittedBy(ADMINISTRATOR, FINANCE);
		refused(() -> decisions.requireMayDecide(administrator(ADMINISTRATOR), ownForFinance),
				"procurement.own-request");
		decisions.requireMayDecide(administrator(DEPUTY), ownForFinance);
	}

	@Test
	void theFinalStepBelongsToThoseWhoGiveFinalApprovals() {
		ProcurementDecisions decisions = new ProcurementDecisions(oneManager());
		ProcurementRequest request = departmentApproved();

		decisions.requireMayDecide(administrator(ADMINISTRATOR), request);
		// The same person may have taken the department's step, standing in.
		ProcurementRequest stoodIn = submittedBy(OFFICER, FINANCE);
		stoodIn.approveForDepartment(ADMINISTRATOR, null, NOW);
		decisions.requireMayDecide(administrator(ADMINISTRATOR), stoodIn);

		refused(() -> decisions.requireMayDecide(departmentManager(MANAGER, ADMINISTRATION), request),
				"procurement.decision-not-allowed");
		ProcurementRequest own = submittedBy(ADMINISTRATOR, ADMINISTRATION);
		own.approveForDepartment(MANAGER, null, NOW);
		refused(() -> decisions.requireMayDecide(administrator(ADMINISTRATOR), own), "procurement.own-request");
		assertThat(decisions.readerFor(administrator(ADMINISTRATOR)).mayDecide(own)).isFalse();
	}

	@Test
	void aRequestWaitsForThoseWhoCanTakeItsNextStepAndNeverForWhoeverAskedForIt() {
		ProcurementDecisions decisions = new ProcurementDecisions(
				oneManager().withAdministrator(ADMINISTRATOR).withAdministrator(DEPUTY));

		// The first step is the department's, so the administrators are not waited for yet.
		assertThat(decisions.whoDecides(submitted())).containsExactly(MANAGER);
		// Finance has no manager, and Administration's only manager wrote this one herself.
		assertThat(decisions.whoDecides(submittedBy(OFFICER, FINANCE))).containsExactlyInAnyOrder(ADMINISTRATOR,
				DEPUTY);
		assertThat(decisions.whoDecides(submittedBy(MANAGER, ADMINISTRATION)))
			.containsExactlyInAnyOrder(ADMINISTRATOR, DEPUTY);
		// An administrator who asked is not waited for, at either step.
		assertThat(decisions.whoDecides(submittedBy(ADMINISTRATOR, FINANCE))).containsExactly(DEPUTY);
		ProcurementRequest own = submittedBy(ADMINISTRATOR, ADMINISTRATION);
		assertThat(decisions.whoDecides(own)).containsExactly(MANAGER);
		own.approveForDepartment(MANAGER, null, NOW);
		assertThat(decisions.whoDecides(own)).containsExactly(DEPUTY);

		// The final step is the administrators', whoever took the first.
		assertThat(decisions.whoDecides(departmentApproved())).containsExactlyInAnyOrder(ADMINISTRATOR, DEPUTY);
		// Nothing else waits for anybody's decision.
		assertThat(decisions.whoDecides(draftBy(OFFICER, ADMINISTRATION))).isEmpty();
		assertThat(decisions.whoDecides(approved())).isEmpty();
	}

	@Test
	void nothingIsDecidedOutsideTheTwoStagesThatWaitForADecision() {
		ProcurementDecisions decisions = new ProcurementDecisions(oneManager());
		for (ProcurementRequest request : List.of(draftBy(OFFICER, ADMINISTRATION), approved(), ordered(), received())) {
			refused(() -> decisions.requireMayDecide(administrator(ADMINISTRATOR), request),
					"procurement.decision-not-allowed");
			assertThat(decisions.readerFor(departmentManager(MANAGER, ADMINISTRATION)).mayDecide(request)).isFalse();
		}
		for (ProcurementStatus status : ProcurementStatus.values()) {
			assertThat(status.awaitsDecision()).as("%s waits for a decision", status)
				.isEqualTo(status == ProcurementStatus.SUBMITTED || status == ProcurementStatus.DEPARTMENT_APPROVED);
		}
	}

}
