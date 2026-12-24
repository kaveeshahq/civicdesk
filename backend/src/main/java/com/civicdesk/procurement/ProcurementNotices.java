package com.civicdesk.procurement;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import com.civicdesk.accesscontrol.InstitutionRole;
import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.notification.Notice;
import com.civicdesk.notification.NotificationKind;
import com.civicdesk.notification.NotificationSubject;
import com.civicdesk.notification.Notifier;
import com.civicdesk.notification.ReminderRound;
import com.civicdesk.notification.ReminderSource;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.stereotype.Component;

/**
 * Who hears what about a procurement request: whoever is to decide it when it waits for a
 * decision, and whoever wrote it when it was decided, sent back or has arrived. Also who is
 * reminded when a decision or a delivery is late.
 *
 * <p>Everyone told here may see the request: whoever wrote it, the managers of its department,
 * and those who see every request.
 */
@Component
class ProcurementNotices implements ReminderSource {

	private final Notifier notifier;

	private final ProcurementDecisions decisions;

	private final MemberDirectory members;

	private final ProcurementRequestRepository requests;

	ProcurementNotices(Notifier notifier, ProcurementDecisions decisions, MemberDirectory members,
			ProcurementRequestRepository requests) {
		this.notifier = notifier;
		this.decisions = decisions;
		this.members = members;
		this.requests = requests;
	}

	/** A request was handed in: whoever takes the first step is told. */
	void handedIn(ProcurementRequest request, InstitutionAccess access) {
		this.notifier.tell(
				notice(NotificationKind.PROCUREMENT_SUBMITTED, request,
						"\"" + request.getTitle() + "\" was handed in and waits for your decision."),
				this.decisions.whoDecides(request), access.membershipId());
	}

	/** The department agreed: whoever gives the final approval is told. */
	void departmentApproved(ProcurementRequest request, InstitutionAccess access) {
		this.notifier.tell(notice(NotificationKind.PROCUREMENT_DEPARTMENT_APPROVED, request,
				"\"" + request.getTitle() + "\" has its department's approval and waits for the final approval."),
				this.decisions.whoDecides(request), access.membershipId());
	}

	/** @param onWhat the supplier and amount it was approved on, as a phrase */
	void approved(ProcurementRequest request, String onWhat, InstitutionAccess access) {
		tellRequester(NotificationKind.PROCUREMENT_APPROVED, request,
				"\"" + request.getTitle() + "\" was approved, " + onWhat + ".", access);
	}

	void rejected(ProcurementRequest request, InstitutionAccess access) {
		tellRequester(NotificationKind.PROCUREMENT_REJECTED, request,
				"\"" + request.getTitle() + "\" was rejected: " + request.getRejectedReason(), access);
	}

	void sentBack(ProcurementRequest request, String why, InstitutionAccess access) {
		tellRequester(NotificationKind.PROCUREMENT_RETURNED, request,
				"\"" + request.getTitle() + "\" was sent back to be changed: " + why, access);
	}

	void arrived(ProcurementRequest request, InstitutionAccess access) {
		tellRequester(NotificationKind.PROCUREMENT_RECEIVED, request,
				"What was ordered for \"" + request.getTitle() + "\" arrived on " + request.getReceivedOn() + ".",
				access);
	}

	/**
	 * Reminds whoever is to decide a request that has waited for them, and those who place the
	 * orders when one should have arrived.
	 */
	@Override
	public void remind(ReminderRound round) {
		int days = round.settings().decisionWaitDays();
		Instant waitingSince = round.now().minus(Duration.ofDays(days));
		List<ProcurementRequest> inHand = this.requests.findByStatusInOrderByCreatedAtAscIdAsc(EnumSet
			.of(ProcurementStatus.SUBMITTED, ProcurementStatus.DEPARTMENT_APPROVED, ProcurementStatus.ORDERED));
		List<UUID> buyers = null;
		for (ProcurementRequest request : inHand) {
			if (request.getStatus() == ProcurementStatus.ORDERED) {
				if (request.getExpectedOn() != null && request.getExpectedOn().isBefore(round.today())) {
					if (buyers == null) {
						buyers = buyers();
					}
					round.remind(notice(NotificationKind.PROCUREMENT_ORDER_OVERDUE, request,
							"Order " + request.getOrderReference() + " for \"" + request.getTitle()
									+ "\" was expected by " + request.getExpectedOn() + " and has not arrived."),
							buyers);
				}
				continue;
			}
			Instant since = (request.getStatus() == ProcurementStatus.SUBMITTED) ? request.getSubmittedAt()
					: request.getDepartmentApprovedAt();
			if (!since.isAfter(waitingSince)) {
				round.remind(notice(NotificationKind.PROCUREMENT_DECISION_WAITING, request,
						"\"" + request.getTitle() + "\" has waited " + days + " days or more for your decision."),
						this.decisions.whoDecides(request));
			}
		}
	}

	/** IT Officers and Asset Managers, as long as those roles let them look after procurement. */
	private List<UUID> buyers() {
		return this.members.findActiveWithRole(InstitutionRole.IT_OFFICER, InstitutionRole.ASSET_MANAGER)
			.stream()
			.filter((member) -> member.may(Authorities.INSTITUTION_PROCUREMENT_MANAGE))
			.map(MemberRef::membershipId)
			.toList();
	}

	private void tellRequester(NotificationKind kind, ProcurementRequest request, String message,
			InstitutionAccess access) {
		this.notifier.tell(notice(kind, request, message), List.of(request.getRequestedBy()), access.membershipId());
	}

	private static Notice notice(NotificationKind kind, ProcurementRequest request, String message) {
		return new Notice(kind, NotificationSubject.PROCUREMENT_REQUEST, request.getId(), request.getRequestNumber(),
				message);
	}

}
