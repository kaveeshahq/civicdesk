package com.civicdesk.accesscontrol;

import java.util.Set;
import java.util.UUID;

/**
 * The few facts about a member that other modules are allowed to see.
 *
 * @param membershipId identifies the member within their institution
 * @param active whether they are a working member right now (not invited, suspended or removed)
 * @param permissions what their current roles permit
 */
public record MemberRef(UUID membershipId, UUID userId, String displayName, boolean active, Set<String> permissions) {

	public MemberRef {
		permissions = Set.copyOf(permissions);
	}

	public boolean may(String permission) {
		return this.permissions.contains(permission);
	}

}
