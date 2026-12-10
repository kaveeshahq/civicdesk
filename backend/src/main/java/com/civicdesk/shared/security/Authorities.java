package com.civicdesk.shared.security;

/**
 * Names of the permissions checked by the application. Endpoints are guarded by what a user
 * may do, not by what kind of user they are, so new roles can be introduced later without
 * touching the endpoints.
 *
 * <p>Permissions starting with {@code institution.} are held within one institution. A user
 * has them only on requests for an institution in which their role grants them.
 */
public final class Authorities {

	/** Create, change, activate, suspend and deactivate institutions. Platform Administrators only. */
	public static final String PLATFORM_INSTITUTION_MANAGE = "platform.institution.manage";

	/** See who belongs to the institution and which roles they hold. */
	public static final String INSTITUTION_MEMBER_VIEW = "institution.member.view";

	/** Invite people, assign and remove roles, suspend and remove members. */
	public static final String INSTITUTION_MEMBER_MANAGE = "institution.member.manage";

	/** See the institution's departments and locations. */
	public static final String INSTITUTION_STRUCTURE_VIEW = "institution.structure.view";

	/** Create and change the institution's departments and locations. */
	public static final String INSTITUTION_STRUCTURE_MANAGE = "institution.structure.manage";

	private Authorities() {
	}

}
