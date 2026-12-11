package com.civicdesk.accesscontrol;

import java.util.Set;

import com.civicdesk.shared.security.Authorities;

/**
 * The built-in roles a member can hold in an institution, and what each one permits.
 *
 * <p>A member may hold several roles; their permissions are added together. Permissions for
 * assets and correspondence are added to these roles as those features are built.
 */
enum InstitutionRole {

	/** Runs the institution's workspace: its people, roles, departments and locations. */
	INSTITUTION_ADMIN("Institution Administrator",
			Set.of(Authorities.INSTITUTION_MEMBER_VIEW, Authorities.INSTITUTION_MEMBER_MANAGE,
					Authorities.INSTITUTION_STRUCTURE_VIEW, Authorities.INSTITUTION_STRUCTURE_MANAGE,
					Authorities.INSTITUTION_CASE_REPORT, Authorities.INSTITUTION_CASE_VIEW_ALL,
					Authorities.INSTITUTION_CASE_MANAGE, Authorities.INSTITUTION_CASE_APPROVE)),

	/** IT operations staff: sees every case and works on them. */
	IT_OFFICER("IT Officer",
			Set.of(Authorities.INSTITUTION_MEMBER_VIEW, Authorities.INSTITUTION_STRUCTURE_VIEW,
					Authorities.INSTITUTION_CASE_REPORT, Authorities.INSTITUTION_CASE_VIEW_ALL,
					Authorities.INSTITUTION_CASE_MANAGE)),

	/** Follows the cases of their own department and decides those waiting for approval. */
	DEPARTMENT_MANAGER("Department Manager",
			Set.of(Authorities.INSTITUTION_MEMBER_VIEW, Authorities.INSTITUTION_STRUCTURE_VIEW,
					Authorities.INSTITUTION_CASE_REPORT, Authorities.INSTITUTION_CASE_VIEW_DEPARTMENT,
					Authorities.INSTITUTION_CASE_APPROVE)),

	/** Any other member of staff: reports cases and follows their own. */
	STAFF("Staff", Set.of(Authorities.INSTITUTION_STRUCTURE_VIEW, Authorities.INSTITUTION_CASE_REPORT));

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
