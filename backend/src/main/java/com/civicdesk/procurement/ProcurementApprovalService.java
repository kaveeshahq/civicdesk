package com.civicdesk.procurement;

import java.util.List;
import java.util.UUID;

import com.civicdesk.procurement.ProcurementService.RequestView;
import com.civicdesk.servicedesk.CaseProcurementEvent;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Approving and rejecting procurement requests.
 *
 * <p>A request is approved in two steps, each by somebody other than whoever asked: first for
 * the department it is for, then finally, for the institution. Who may take which step is
 * decided by {@link ProcurementDecisions}. The final approval is given on the quotation the
 * request recommends, and fixes the quotations as they stand.
 */
@Service
class ProcurementApprovalService {

	private final ProcurementService requests;

	private final ProcurementRequestRepository repository;

	private final ProcurementQuotationRepository quotations;

	private final ProcurementActivityRepository activities;

	private final ProcurementDecisions decisions;

	private final ProcurementNotices notices;

	ProcurementApprovalService(ProcurementService requests, ProcurementRequestRepository repository,
			ProcurementQuotationRepository quotations, ProcurementActivityRepository activities,
			ProcurementDecisions decisions, ProcurementNotices notices) {
		this.notices = notices;
		this.requests = requests;
		this.repository = repository;
		this.quotations = quotations;
		this.activities = activities;
		this.decisions = decisions;
	}

	/**
	 * Takes the step the request is waiting for: the department's approval for one that was
	 * handed in, the final approval for one its department agreed to.
	 * @param note anything the approver wants to say; may be left out
	 */
	@Transactional
	RequestView approve(UUID id, String note, InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadVisible(id, access);
		ProcurementStatus from = request.getStatus();
		ProcurementStatus to = (from == ProcurementStatus.DEPARTMENT_APPROVED) ? ProcurementStatus.APPROVED
				: ProcurementStatus.DEPARTMENT_APPROVED;
		request.requireMove(to);
		this.decisions.requireMayDecide(access, request);
		String said = ProcurementRequest.tidy(note);
		if (to == ProcurementStatus.DEPARTMENT_APPROVED) {
			request.approveForDepartment(access.membershipId(), note, ProcurementService.now());
			this.repository.saveAndFlush(request);
			this.notices.departmentApproved(request, access);
		}
		else {
			ProcurementQuotation chosen = requireApprovable(request);
			request.approve(access.membershipId(), note, chosen, ProcurementService.now());
			this.repository.saveAndFlush(request);
			String onWhat = "On the quotation from " + chosen.described();
			said = (said != null) ? onWhat + ". " + said : onWhat;
			String fromWhom = "to be bought from " + chosen.getSupplier() + " for "
					+ Money.rupees(request.getApprovedAmount());
			this.requests.tellCase(request, CaseProcurementEvent.APPROVED, access, ". Approved, " + fromWhom);
			this.notices.approved(request, fromWhom, access);
		}
		this.activities
			.save(ProcurementActivity.statusChanged(request.getId(), access.membershipId(), from, to, said));
		return this.requests.describe(request, access);
	}

	/**
	 * Refuses the request at the step it is waiting for. It ends there.
	 * @param reason why; whoever asked will read it
	 */
	@Transactional
	RequestView reject(UUID id, String reason, InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadVisible(id, access);
		request.requireMove(ProcurementStatus.REJECTED);
		this.decisions.requireMayDecide(access, request);
		ProcurementStatus from = request.reject(access.membershipId(), reason, ProcurementService.now());
		this.repository.saveAndFlush(request);
		this.activities.save(ProcurementActivity.statusChanged(request.getId(), access.membershipId(), from,
				ProcurementStatus.REJECTED, request.getRejectedReason()));
		this.requests.tellCase(request, CaseProcurementEvent.REJECTED, access,
				". Rejected: " + request.getRejectedReason());
		this.notices.rejected(request, access);
		return this.requests.describe(request, access);
	}

	/**
	 * The quotation the request is finally approved on: the one it recommends, as long as the
	 * supplier's offer still stands and, if it is not the cheapest, the request says why.
	 */
	private ProcurementQuotation requireApprovable(ProcurementRequest request) {
		List<ProcurementQuotation> current = this.quotations.findByRequestIdAndWithdrawnAtIsNull(request.getId());
		ProcurementQuotation recommended = current.stream()
			.filter(ProcurementQuotation::isRecommended)
			.findFirst()
			.orElseThrow(() -> new ConflictException("procurement.recommendation-required",
					request.getRequestNumber() + " recommends no quotation. A request is approved on the quotation"
							+ " to buy from, so one has to be recommended first."));
		if (recommended.isExpired(this.requests.today())) {
			throw new ConflictException("procurement.quotation-expired",
					"The quotation from " + recommended.getSupplier() + " was valid until "
							+ recommended.getValidUntil() + ". Have the supplier confirm it and correct the day,"
							+ " or recommend another quotation.");
		}
		this.requests.requireRecommendationExplained(request);
		return recommended;
	}

}
