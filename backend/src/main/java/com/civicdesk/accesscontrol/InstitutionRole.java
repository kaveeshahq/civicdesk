package com.civicdesk.accesscontrol;

import java.util.Set;

import com.civicdesk.shared.security.Authorities;

/**
 * The built-in roles a member can hold in an institution, and what each one permits.
 *
 * <p>A member may hold several roles; their permissions are added together. Permissions for
 * IT cases, assets and correspondence are added to these roles as those features are built.
 */
enum InstitutionRole {

	/** Runs the institution's workspace: its people, roles, departments and locations. */
	INSTITUTION_ADMIN("Institution Administrator",
			Set.of(Authorities.INSTITUTION_MEMBER_VIEW, Authorities.INSTITUTION_MEMBER_MANAGE,
					Authorities.INSTITUTION_STRUCTURE_VIEW, Authorities.INSTITUTION_STRUCTURE_MANAGE)),

	/** IT operations staff. */
	IT_OFFICER("IT Officer", Set.of(Authorities.INSTITUTION_MEMBER_VIEW, Authorities.INSTITUTION_STRUCTURE_VIEW)),

	/** Reviews and approves requests for a department. */
	DEPARTMENT_MANAGER("Department Manager",
			Set.of(Authorities.INSTITUTION_MEMBER_VIEW, Authorities.INSTITUTION_STRUCTURE_VIEW)),

	/** Any other member of staff. */
	STAFF("Staff", Set.of(Authorities.INSTITUTION_STRUCTURE_VIEW));

	private final String displayName;

	private final Set<String> permissions;

	InstitutionRole(String displayName, Set<String> permissions) {
		this.displayName = displayName;
		this.permissions = permissions;
	}

	String displayName() {
		return this.displayName;
	}

	Set<String> permissions() {
		return this.permissions;
	}

}
