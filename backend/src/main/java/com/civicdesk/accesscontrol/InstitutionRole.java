package com.civicdesk.accesscontrol;

import java.util.Set;

import com.civicdesk.shared.security.Authorities;

/**
 * The built-in roles a member can hold in an institution, and what each one permits.
 *
 * <p>A member may hold several roles; their permissions are added together.
 */
public enum InstitutionRole {

	/**
	 * Runs the institution's workspace: its people, roles, departments and locations. Gives
	 * procurement requests their final approval.
	 */
	INSTITUTION_ADMIN("Institution Administrator",
			Set.of(Authorities.INSTITUTION_MEMBER_VIEW, Authorities.INSTITUTION_MEMBER_MANAGE,
					Authorities.INSTITUTION_STRUCTURE_VIEW, Authorities.INSTITUTION_STRUCTURE_MANAGE,
					Authorities.INSTITUTION_CASE_REPORT, Authorities.INSTITUTION_CASE_VIEW_ALL,
					Authorities.INSTITUTION_CASE_MANAGE, Authorities.INSTITUTION_CASE_APPROVE,
					Authorities.INSTITUTION_CORRESPONDENCE_VIEW, Authorities.INSTITUTION_CORRESPONDENCE_MANAGE,
					Authorities.INSTITUTION_TRANSFER_VIEW, Authorities.INSTITUTION_TRANSFER_MANAGE,
					Authorities.INSTITUTION_ASSET_VIEW, Authorities.INSTITUTION_ASSET_MANAGE,
					Authorities.INSTITUTION_ASSET_VIEW_OWN, Authorities.INSTITUTION_INCIDENT_VIEW,
					Authorities.INSTITUTION_INCIDENT_MANAGE, Authorities.INSTITUTION_INCIDENT_VIEW_CURRENT,
					Authorities.INSTITUTION_PROBLEM_VIEW, Authorities.INSTITUTION_PROBLEM_MANAGE,
					Authorities.INSTITUTION_PROCUREMENT_REQUEST, Authorities.INSTITUTION_PROCUREMENT_MANAGE,
					Authorities.INSTITUTION_PROCUREMENT_APPROVE)),

	/**
	 * IT operations staff: sees every case and works on them, keeps the correspondence register
	 * and the asset register, looks after equipment transfers, records and handles incidents and
	 * problems, and looks after procurement requests.
	 */
	IT_OFFICER("IT Officer",
			Set.of(Authorities.INSTITUTION_MEMBER_VIEW, Authorities.INSTITUTION_STRUCTURE_VIEW,
					Authorities.INSTITUTION_CASE_REPORT, Authorities.INSTITUTION_CASE_VIEW_ALL,
					Authorities.INSTITUTION_CASE_MANAGE, Authorities.INSTITUTION_CORRESPONDENCE_VIEW,
					Authorities.INSTITUTION_CORRESPONDENCE_MANAGE, Authorities.INSTITUTION_TRANSFER_VIEW,
					Authorities.INSTITUTION_TRANSFER_MANAGE, Authorities.INSTITUTION_ASSET_VIEW,
					Authorities.INSTITUTION_ASSET_MANAGE, Authorities.INSTITUTION_ASSET_VIEW_OWN,
					Authorities.INSTITUTION_INCIDENT_VIEW, Authorities.INSTITUTION_INCIDENT_MANAGE,
					Authorities.INSTITUTION_INCIDENT_VIEW_CURRENT, Authorities.INSTITUTION_PROBLEM_VIEW,
					Authorities.INSTITUTION_PROBLEM_MANAGE, Authorities.INSTITUTION_PROCUREMENT_REQUEST,
					Authorities.INSTITUTION_PROCUREMENT_MANAGE)),

	/**
	 * Keeps the asset register without being IT staff, such as a store keeper. Sees who works
	 * here and where, because equipment is held by people and kept at locations, and reports
	 * cases like any member of staff. Looks after procurement requests, since what is bought ends
	 * up in the register.
	 */
	ASSET_MANAGER("Asset Manager",
			Set.of(Authorities.INSTITUTION_MEMBER_VIEW, Authorities.INSTITUTION_STRUCTURE_VIEW,
					Authorities.INSTITUTION_CASE_REPORT, Authorities.INSTITUTION_ASSET_VIEW,
					Authorities.INSTITUTION_ASSET_MANAGE, Authorities.INSTITUTION_ASSET_VIEW_OWN,
					Authorities.INSTITUTION_INCIDENT_VIEW_CURRENT, Authorities.INSTITUTION_PROCUREMENT_REQUEST,
					Authorities.INSTITUTION_PROCUREMENT_MANAGE)),

	/**
	 * Follows the cases of their own department and decides those waiting for approval, and sees
	 * the equipment their department has. Asks for things to be bought for their department,
	 * follows what was asked for it, and approves or rejects what others asked for it.
	 */
	DEPARTMENT_MANAGER("Department Manager",
			Set.of(Authorities.INSTITUTION_MEMBER_VIEW, Authorities.INSTITUTION_STRUCTURE_VIEW,
					Authorities.INSTITUTION_CASE_REPORT, Authorities.INSTITUTION_CASE_VIEW_DEPARTMENT,
					Authorities.INSTITUTION_CASE_APPROVE, Authorities.INSTITUTION_ASSET_VIEW_OWN,
					Authorities.INSTITUTION_ASSET_VIEW_DEPARTMENT, Authorities.INSTITUTION_INCIDENT_VIEW_CURRENT,
					Authorities.INSTITUTION_PROCUREMENT_REQUEST, Authorities.INSTITUTION_PROCUREMENT_VIEW_DEPARTMENT,
					Authorities.INSTITUTION_PROCUREMENT_APPROVE_DEPARTMENT)),

	/**
	 * Any other member of staff: reports cases, follows their own, sees the equipment they hold
	 * and what is disrupted right now.
	 */
	STAFF("Staff", Set.of(Authorities.INSTITUTION_STRUCTURE_VIEW, Authorities.INSTITUTION_CASE_REPORT,
			Authorities.INSTITUTION_ASSET_VIEW_OWN, Authorities.INSTITUTION_INCIDENT_VIEW_CURRENT));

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
