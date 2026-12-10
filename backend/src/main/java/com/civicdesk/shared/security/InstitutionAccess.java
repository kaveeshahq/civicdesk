package com.civicdesk.shared.security;

import java.util.Set;
import java.util.UUID;

/**
 * What the signed-in user is within the institution named in the request URL: their
 * membership, the roles they hold there, and what those roles permit.
 *
 * <p>It is worked out afresh for every request and attached to the request under
 * {@link #REQUEST_ATTRIBUTE}. A controller can take it as a parameter with
 * {@code @RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE)}.
 */
public record InstitutionAccess(UUID institutionId, UUID membershipId, Set<String> roles, Set<String> permissions) {

	public static final String REQUEST_ATTRIBUTE = "civicdesk.institutionAccess";

	public InstitutionAccess {
		roles = Set.copyOf(roles);
		permissions = Set.copyOf(permissions);
	}

}
