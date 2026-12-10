package com.civicdesk.identity;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What other modules may do with sign-in accounts. This is the only way into this module from
 * outside it, apart from {@link com.civicdesk.shared.security.AuthenticatedUser}.
 *
 * <p>An account is one person, across every institution they belong to. For that reason this
 * interface offers no way to change an existing password or email: an administrator of one
 * institution must never be able to take over an account that also exists elsewhere.
 */
public interface UserAccounts {

	/** The shortest password accepted anywhere in the application. */
	int MINIMUM_PASSWORD_LENGTH = 12;

	int MAXIMUM_PASSWORD_LENGTH = 200;

	Optional<UserRef> findByEmail(String email);

	Optional<UserRef> findById(UUID userId);

	/** Looks up several accounts at once. Ids that are not found are left out of the result. */
	Map<UUID, UserRef> findByIds(Collection<UUID> userIds);

	/**
	 * Creates an account for someone who has been invited. It has no password, so it cannot
	 * be signed in to until the person sets one with {@link #setInitialPassword}.
	 */
	UserRef createInvited(String email, String displayName);

	/**
	 * Sets the password of an account that does not have one yet.
	 * @throws IllegalStateException if the account already has a password
	 * @throws IllegalArgumentException if the password is too short or too long
	 */
	void setInitialPassword(UUID userId, String password);

	/** Whether the account currently holds an active platform-administrator grant. */
	boolean isPlatformAdministrator(UUID userId);

}
