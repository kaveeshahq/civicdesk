package com.civicdesk.shared.security;

/**
 * Names of the permissions checked by the application. Endpoints are guarded by what a user
 * may do, not by what kind of user they are, so new roles can be introduced later without
 * touching the endpoints.
 */
public final class Authorities {

	/** Create, change, activate, suspend and deactivate institutions. Platform Administrators only. */
	public static final String PLATFORM_INSTITUTION_MANAGE = "platform.institution.manage";

	private Authorities() {
	}

}
