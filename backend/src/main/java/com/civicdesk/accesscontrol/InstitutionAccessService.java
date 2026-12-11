package com.civicdesk.accesscontrol;

import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import com.civicdesk.institution.ActivationPrecondition;
import com.civicdesk.institution.InstitutionDirectory;
import com.civicdesk.shared.error.ForbiddenException;
import com.civicdesk.shared.security.AuthenticatedUser;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import com.civicdesk.shared.security.InstitutionAccessResolver;
import com.civicdesk.shared.tenancy.InstitutionContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Decides, for every request made inside an institution, whether the signed-in person may
 * work there and what they may do.
 */
@Service
class InstitutionAccessService implements InstitutionAccessResolver, ActivationPrecondition {

	private final InstitutionMembershipRepository memberships;

	private final MembershipRoleAssignmentRepository roleAssignments;

	private final InstitutionDirectory institutions;

	InstitutionAccessService(InstitutionMembershipRepository memberships,
			MembershipRoleAssignmentRepository roleAssignments, InstitutionDirectory institutions) {
		this.memberships = memberships;
		this.roleAssignments = roleAssignments;
		this.institutions = institutions;
	}

	@Override
	@Transactional(readOnly = true)
	public InstitutionAccess resolve(AuthenticatedUser user, UUID institutionId) {
		// Platform administration and institution data are kept apart: someone who manages
		// the platform does not work inside any institution, whatever the tables say.
		if (holdsPlatformAuthority(user)) {
			throw new ForbiddenException("institution.platform-administrator-not-allowed",
					"Platform Administrators cannot work inside an institution.");
		}
		// "Not a member" and "no such institution" are deliberately the same answer.
		InstitutionMembership membership = this.memberships.findByUserId(user.userId())
			.filter((candidate) -> candidate.getStatus() == MembershipStatus.ACTIVE)
			.orElseThrow(InstitutionAccessResolver::unknownInstitution);
		// A member is told plainly when their institution is suspended or not yet active.
		this.institutions.requireActive(institutionId);

		Set<String> roles = new TreeSet<>();
		Set<String> permissions = new TreeSet<>();
		for (MembershipRoleAssignment assignment : this.roleAssignments
			.findByMembershipIdAndRevokedAtIsNull(membership.getId())) {
			roles.add(assignment.getRole().name());
			permissions.addAll(assignment.getRole().permissions());
		}
		return new InstitutionAccess(institutionId, membership.getId(), membership.getDepartmentId(),
				membership.getLocationId(), roles, permissions);
	}

	/**
	 * An institution with nobody in charge must not go live. An administrator who has been
	 * invited but has not accepted yet counts: the platform has done its part.
	 */
	@Override
	public Optional<String> reasonActivationIsBlocked(UUID institutionId) {
		long administrators = InstitutionContext.call(institutionId,
				() -> this.roleAssignments.countInvitedOrActiveHolders(InstitutionRole.INSTITUTION_ADMIN));
		return (administrators > 0) ? Optional.empty()
				: Optional.of("Assign at least one Institution Administrator before activating the institution.");
	}

	private static boolean holdsPlatformAuthority(AuthenticatedUser user) {
		return user.getAuthorities()
			.stream()
			.anyMatch((authority) -> Authorities.PLATFORM_INSTITUTION_MANAGE.equals(authority.getAuthority()));
	}

}
