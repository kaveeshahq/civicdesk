package com.civicdesk.servicedesk;

import java.util.ArrayList;
import java.util.List;

import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/**
 * Who may see which cases within an institution.
 *
 * <ul>
 * <li>IT staff and administrators see every case.</li>
 * <li>Everyone sees the cases they reported.</li>
 * <li>A department manager also sees the cases of the department they are placed in.</li>
 * </ul>
 *
 * <p>The rule is written twice, once for a single case and once as a database filter for
 * lists. A test checks that the two always agree.
 */
final class CaseVisibility {

	private CaseVisibility() {
	}

	static boolean canSee(InstitutionAccess access, ServiceCase serviceCase) {
		if (access.may(Authorities.INSTITUTION_CASE_VIEW_ALL)) {
			return true;
		}
		if (access.membershipId().equals(serviceCase.getReportedBy())) {
			return true;
		}
		return seesOwnDepartment(access) && access.departmentId().equals(serviceCase.getDepartmentId());
	}

	static Specification<ServiceCase> visibleTo(InstitutionAccess access) {
		return (root, query, builder) -> {
			if (access.may(Authorities.INSTITUTION_CASE_VIEW_ALL)) {
				return builder.conjunction();
			}
			List<Predicate> anyOf = new ArrayList<>();
			anyOf.add(builder.equal(root.get("reportedBy"), access.membershipId()));
			if (seesOwnDepartment(access)) {
				anyOf.add(builder.equal(root.get("departmentId"), access.departmentId()));
			}
			return builder.or(anyOf.toArray(Predicate[]::new));
		};
	}

	private static boolean seesOwnDepartment(InstitutionAccess access) {
		return access.may(Authorities.INSTITUTION_CASE_VIEW_DEPARTMENT) && access.departmentId() != null;
	}

}
