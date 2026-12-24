package com.civicdesk.procurement;

import java.util.ArrayList;
import java.util.List;

import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/**
 * Who may see which procurement requests within an institution, and who may work on them.
 *
 * <ul>
 * <li>Those who look after procurement see every request and may work on any of them.</li>
 * <li>Everyone who may write requests sees their own and may work on them.</li>
 * <li>A department manager also sees the requests made for the department they are placed in,
 * but does not change other people's.</li>
 * </ul>
 *
 * <p>The rule for seeing is written twice, once for a single request and once as a database
 * filter for lists. A test checks that the two always agree.
 */
final class ProcurementVisibility {

	private ProcurementVisibility() {
	}

	static boolean canSee(InstitutionAccess access, ProcurementRequest request) {
		if (access.may(Authorities.INSTITUTION_PROCUREMENT_MANAGE)) {
			return true;
		}
		if (isOwn(access, request)) {
			return true;
		}
		return seesOwnDepartment(access) && access.departmentId().equals(request.getDepartmentId());
	}

	static Specification<ProcurementRequest> visibleTo(InstitutionAccess access) {
		return (root, query, builder) -> {
			if (access.may(Authorities.INSTITUTION_PROCUREMENT_MANAGE)) {
				return builder.conjunction();
			}
			List<Predicate> anyOf = new ArrayList<>();
			if (access.may(Authorities.INSTITUTION_PROCUREMENT_REQUEST)) {
				anyOf.add(builder.equal(root.get("requestedBy"), access.membershipId()));
			}
			if (seesOwnDepartment(access)) {
				anyOf.add(builder.equal(root.get("departmentId"), access.departmentId()));
			}
			return anyOf.isEmpty() ? builder.disjunction() : builder.or(anyOf.toArray(Predicate[]::new));
		};
	}

	/** Whether the member may change the request, add quotations to it and move it on. */
	static boolean canWorkOn(InstitutionAccess access, ProcurementRequest request) {
		return access.may(Authorities.INSTITUTION_PROCUREMENT_MANAGE) || isOwn(access, request);
	}

	private static boolean isOwn(InstitutionAccess access, ProcurementRequest request) {
		return access.may(Authorities.INSTITUTION_PROCUREMENT_REQUEST)
				&& access.membershipId().equals(request.getRequestedBy());
	}

	private static boolean seesOwnDepartment(InstitutionAccess access) {
		return access.may(Authorities.INSTITUTION_PROCUREMENT_VIEW_DEPARTMENT) && access.departmentId() != null;
	}

}
