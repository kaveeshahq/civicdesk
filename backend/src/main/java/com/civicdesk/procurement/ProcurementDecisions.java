package com.civicdesk.procurement;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.shared.error.ForbiddenException;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.stereotype.Component;

/**
 * Who may approve or reject a procurement request, at the step it is waiting for.
 *
 * <ul>
 * <li>Nobody decides a request they asked for themselves, at either step.</li>
 * <li>The first step belongs to the department the request is for: to anyone placed in it who
 * may approve for their department.</li>
 * <li>Where the department has nobody who could take the first step, because it has no such
 * member or its only one asked for the request, whoever gives final approvals takes it in
 * their place.</li>
 * <li>The final step belongs to those who give final approvals.</li>
 * </ul>
 *
 * <p>One person may take both steps, as long as the request is not their own: two people have
 * then still looked at it.
 */
@Component
class ProcurementDecisions {

	private final MemberDirectory members;

	ProcurementDecisions(MemberDirectory members) {
		this.members = members;
	}

	/** Refuses unless the member may approve or reject the request where it stands. */
	void requireMayDecide(InstitutionAccess access, ProcurementRequest request) {
		Refusal refusal = refusal(access, request, new HashMap<>());
		if (refusal != null) {
			throw new ForbiddenException(refusal.code(), refusal.message());
		}
	}

	/** Answers for one reader across many requests, asking about each department only once. */
	Reader readerFor(InstitutionAccess access) {
		Map<UUID, Set<UUID>> departments = new HashMap<>();
		return (request) -> refusal(access, request, departments) == null;
	}

	/**
	 * Why the member may not decide the request, or {@code null} if they may.
	 * @param departments what is already known of who decides for which department
	 */
	private Refusal refusal(InstitutionAccess access, ProcurementRequest request, Map<UUID, Set<UUID>> departments) {
		ProcurementStatus status = request.getStatus();
		String number = request.getRequestNumber();
		if (!status.awaitsDecision()) {
			return new Refusal("procurement.decision-not-allowed",
					number + " is not waiting to be approved or rejected.");
		}
		boolean finalApprover = access.may(Authorities.INSTITUTION_PROCUREMENT_APPROVE);
		boolean ofTheDepartment = access.may(Authorities.INSTITUTION_PROCUREMENT_APPROVE_DEPARTMENT)
				&& request.getDepartmentId().equals(access.departmentId());
		if (access.membershipId().equals(request.getRequestedBy()) && (finalApprover || ofTheDepartment)) {
			return new Refusal("procurement.own-request",
					"You asked for " + number + " yourself, so somebody else decides it.");
		}
		if (status == ProcurementStatus.DEPARTMENT_APPROVED) {
			return finalApprover ? null : new Refusal("procurement.decision-not-allowed", number
					+ " has its department's approval and is waiting for the institution's final approval.");
		}
		if (ofTheDepartment) {
			return null;
		}
		if (!finalApprover) {
			return new Refusal("procurement.decision-not-allowed",
					number + " is waiting for a manager of the department it is for.");
		}
		Set<UUID> deciders = departments.computeIfAbsent(request.getDepartmentId(), this::decidersOf);
		boolean somebodyElseCan = deciders.stream().anyMatch((member) -> !member.equals(request.getRequestedBy()));
		return somebodyElseCan ? new Refusal("procurement.department-decides-first", number
				+ " is waiting for a manager of the department it is for. You give the final approval afterwards.")
				: null;
	}

	/** The working members of the department who may take the first step for it. */
	/**
	 * The members a request that awaits a decision is waiting for: the managers of its
	 * department for the first step, or those who give the final approval when the department
	 * has nobody who can decide; those who give the final approval for the second. Whoever asked
	 * is never among them. Empty when the request awaits no decision.
	 */
	List<UUID> whoDecides(ProcurementRequest request) {
		ProcurementStatus status = request.getStatus();
		if (!status.awaitsDecision()) {
			return List.of();
		}
		if (status == ProcurementStatus.SUBMITTED) {
			List<UUID> ofTheDepartment = decidersOf(request.getDepartmentId()).stream()
				.filter((member) -> !member.equals(request.getRequestedBy()))
				.sorted()
				.toList();
			if (!ofTheDepartment.isEmpty()) {
				return ofTheDepartment;
			}
		}
		return this.members.findActiveHolding(Authorities.INSTITUTION_PROCUREMENT_APPROVE)
			.stream()
			.map(MemberRef::membershipId)
			.filter((member) -> !member.equals(request.getRequestedBy()))
			.sorted()
			.toList();
	}

	private Set<UUID> decidersOf(UUID departmentId) {
		return this.members.findActiveInDepartment(departmentId)
			.stream()
			.filter((member) -> member.may(Authorities.INSTITUTION_PROCUREMENT_APPROVE_DEPARTMENT))
			.map(MemberRef::membershipId)
			.collect(Collectors.toSet());
	}

	private record Refusal(String code, String message) {
	}

	/** One reader's answers about the requests put to them. */
	@FunctionalInterface
	interface Reader {

		/** Whether the reader may approve or reject the request now. */
		boolean mayDecide(ProcurementRequest request);

	}

}
