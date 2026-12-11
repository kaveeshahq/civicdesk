package com.civicdesk.shared.security;

import java.util.Set;
import java.util.UUID;

/**
 * What the signed-in user is within the institution named in the request URL: their
 * membership, where they are placed, the roles they hold there, and what those roles permit.
 *
 * <p>It is worked out afresh for every request and attached to the request under
 * {@link #REQUEST_ATTRIBUTE}. A controller can take it as a parameter with
 * {@code @RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE)}.
 *
 * @param departmentId the department the member is placed in, or {@code null}
 * @param locationId the location the member is placed at, or {@code null}
 */
public record InstitutionAccess(UUID institutionId, UUID membershipId, UUID departmentId, UUID locationId,
		Set<String> roles, Set<String> permissions) {

	public static final String REQUEST_ATTRIBUTE = "civicdesk.institutionAccess";

	public InstitutionAccess {
		roles = Set.copyOf(roles);
		permissions = Set.copyOf(permissions);
	}

	public boolean may(String permission) {
		return this.permissions.contains(permission);
	}

}
