package com.civicdesk.accesscontrol;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.civicdesk.shared.error.ConflictException;

import org.springframework.stereotype.Component;

/**
 * Changes which roles a member holds, and guards the one rule that must never be broken: an
 * institution always keeps at least one working Institution Administrator. Without one,
 * nobody inside the institution could manage it any more.
 *
 * <p>Every method must be called inside a transaction.
 */
@Component
class MembershipRoles {

	private final MembershipRoleAssignmentRepository roleAssignments;

	MembershipRoles(MembershipRoleAssignmentRepository roleAssignments) {
		this.roleAssignments = roleAssignments;
	}

	/**
	 * Makes the member hold exactly the given roles: roles they have but should not are
	 * revoked, roles they lack are added, and roles they already hold are left untouched.
	 * @param actorId the signed-in user making the change, recorded against revoked roles
	 */
	void replace(UUID membershipId, Set<InstitutionRole> roles, UUID actorId) {
		Set<InstitutionRole> missing = EnumSet.noneOf(InstitutionRole.class);
		missing.addAll(roles);
		for (MembershipRoleAssignment current : this.roleAssignments
			.findByMembershipIdAndRevokedAtIsNull(membershipId)) {
			if (!missing.remove(current.getRole())) {
				current.revoke(now(), actorId);
			}
		}
		// Written out before adding, so that a role being re-granted in the same request
		// does not collide with the one just revoked.
		this.roleAssignments.flush();
		for (InstitutionRole role : missing) {
			this.roleAssignments.save(MembershipRoleAssignment.of(membershipId, role));
		}
		this.roleAssignments.flush();
	}

	void revokeAll(UUID membershipId, UUID actorId) {
		replace(membershipId, Set.of(), actorId);
	}

	/** The roles each of the given members currently holds. Members with no role are absent. */
	Map<UUID, Set<InstitutionRole>> currentRolesOf(Collection<UUID> membershipIds) {
		Map<UUID, Set<InstitutionRole>> roles = new HashMap<>();
		for (MembershipRoleAssignment assignment : this.roleAssignments
			.findByMembershipIdInAndRevokedAtIsNull(membershipIds)) {
			roles.computeIfAbsent(assignment.getMembershipId(), (id) -> EnumSet.noneOf(InstitutionRole.class))
				.add(assignment.getRole());
		}
		return roles;
	}

	/**
	 * Call before any change that could take an administrator away (changing roles,
	 * suspending or removing a member). It makes such changes wait for one another, so two
	 * administrators cannot remove each other at the same instant.
	 */
	void serialiseAdministratorChanges() {
		this.roleAssignments.lockCurrentHolders(InstitutionRole.INSTITUTION_ADMIN);
	}

	/**
	 * Call after the change. If it left the institution with no working administrator, the
	 * change is refused, and because this throws, the whole transaction is undone.
	 */
	void requireAWorkingAdministrator() {
		if (this.roleAssignments.countActiveHolders(InstitutionRole.INSTITUTION_ADMIN) == 0) {
			throw new ConflictException("membership.last-administrator",
					"This would leave the institution without a working Institution Administrator."
							+ " Make someone else an administrator first.");
		}
	}

	private static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}

}
