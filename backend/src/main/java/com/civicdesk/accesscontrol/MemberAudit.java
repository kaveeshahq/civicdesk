package com.civicdesk.accesscontrol;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.civicdesk.identity.UserAccounts;
import com.civicdesk.identity.UserRef;
import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.organization.UnitRef;
import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import com.civicdesk.shared.audit.AuditTrail;

import org.springframework.stereotype.Component;

/**
 * Writes what is done to the institution's people into its audit log: who was invited as
 * what, who joined, whose roles or placement changed, who was suspended, let back in or
 * removed. A member is quoted by their email, and named in the sentence.
 */
@Component
class MemberAudit {

	private final AuditTrail audit;

	private final UserAccounts accounts;

	private final OrganizationDirectory organization;

	MemberAudit(AuditTrail audit, UserAccounts accounts, OrganizationDirectory organization) {
		this.audit = audit;
		this.accounts = accounts;
		this.organization = organization;
	}

	/**
	 * @param again whether the person had been invited or been a member before
	 * @param actor the membership of whoever invited them, or {@code null} for the platform's
	 * administration
	 */
	void invited(InstitutionMembership membership, UserRef account, Set<InstitutionRole> roles, boolean again,
			UUID actor) {
		String detail = account.displayName() + " as " + roles(roles)
				+ placedIn(membership.getDepartmentId(), membership.getLocationId())
				+ (again ? " (invited again)" : "");
		write(Action.INVITED, membership, account, detail, actor);
	}

	/** The person accepted their invitation. It is their own doing. */
	void joined(InstitutionMembership membership, UserRef account) {
		write(Action.JOINED, membership, account, account.displayName() + " accepted the invitation",
				membership.getId());
	}

	/** Writes a line for the roles and one for the placement, each only if it changed. */
	void changed(InstitutionMembership membership, Set<InstitutionRole> rolesBefore, Set<InstitutionRole> rolesAfter,
			UUID departmentBefore, UUID locationBefore, UUID actor) {
		UserRef account = account(membership);
		if (!rolesBefore.equals(rolesAfter)) {
			write(Action.ROLES_CHANGED, membership, account,
					account.displayName() + " from " + roles(rolesBefore) + " to " + roles(rolesAfter), actor);
		}
		if (!Objects.equals(departmentBefore, membership.getDepartmentId())
				|| !Objects.equals(locationBefore, membership.getLocationId())) {
			write(Action.PLACEMENT_CHANGED, membership, account,
					account.displayName() + " from " + place(departmentBefore, locationBefore) + " to "
							+ place(membership.getDepartmentId(), membership.getLocationId()),
					actor);
		}
	}

	void suspended(InstitutionMembership membership, UUID actor) {
		UserRef account = account(membership);
		write(Action.SUSPENDED, membership, account, account.displayName(), actor);
	}

	void reinstated(InstitutionMembership membership, UUID actor) {
		UserRef account = account(membership);
		write(Action.REINSTATED, membership, account, account.displayName(), actor);
	}

	/** @param wasInvited whether they had not accepted yet, so that it was an invitation that ended */
	void removed(InstitutionMembership membership, boolean wasInvited, UUID actor) {
		UserRef account = account(membership);
		write(Action.REMOVED, membership, account,
				account.displayName() + (wasInvited ? ", whose invitation was still open" : ""), actor);
	}

	private void write(Action action, InstitutionMembership membership, UserRef account, String detail, UUID actor) {
		this.audit
			.record(AuditEntry.of(AuditArea.MEMBER, action, membership.getId(), account.email(), detail, actor));
	}

	private UserRef account(InstitutionMembership membership) {
		return this.accounts.findById(membership.getUserId()).orElseThrow();
	}

	private static String roles(Collection<InstitutionRole> roles) {
		if (roles.isEmpty()) {
			return "no role";
		}
		return roles.stream().map(InstitutionRole::displayName).sorted().collect(Collectors.joining(", "));
	}

	private String placedIn(UUID departmentId, UUID locationId) {
		return (departmentId == null && locationId == null) ? "" : ", placed in " + place(departmentId, locationId);
	}

	private String place(UUID departmentId, UUID locationId) {
		if (departmentId == null && locationId == null) {
			return "no department or location";
		}
		UnitRef department = (departmentId != null)
				? this.organization.findDepartments(List.of(departmentId)).get(departmentId) : null;
		UnitRef location = (locationId != null) ? this.organization.findLocations(List.of(locationId)).get(locationId)
				: null;
		return ((department != null) ? department.name() : "no department") + ", "
				+ ((location != null) ? location.name() : "no location");
	}

	enum Action {

		INVITED, JOINED, ROLES_CHANGED, PLACEMENT_CHANGED, SUSPENDED, REINSTATED, REMOVED

	}

}
