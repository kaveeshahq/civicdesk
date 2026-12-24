package com.civicdesk.identity;

import java.util.List;

import com.civicdesk.shared.security.AuthenticatedUser;
import com.civicdesk.shared.security.Authorities;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Looks up an account for sign-in and works out what it may do.
 *
 * <p>Authorities are read from the database on every request, so revoking a grant or
 * disabling an account takes effect immediately.
 */
@Service
class PlatformUserDetailsService implements UserDetailsService {

	private final UserAccountRepository accounts;

	private final PlatformAdminGrantRepository grants;

	PlatformUserDetailsService(UserAccountRepository accounts, PlatformAdminGrantRepository grants) {
		this.accounts = accounts;
		this.grants = grants;
	}

	@Override
	@Transactional(readOnly = true)
	public UserDetails loadUserByUsername(String username) {
		UserAccount account = this.accounts.findByEmail(UserAccount.normalizeEmail(username))
			// An account without a password cannot sign in this way; treat it as unknown.
			.filter((candidate) -> candidate.getPasswordHash() != null)
			.orElseThrow(() -> new UsernameNotFoundException("No account can sign in with that email"));
		List<String> authorities = this.grants.existsByUserIdAndRevokedAtIsNull(account.getId())
				? List.of(Authorities.PLATFORM_INSTITUTION_MANAGE, Authorities.PLATFORM_AUDIT_VIEW) : List.of();
		return new AuthenticatedUser(account.getId(), account.getEmail(), account.getDisplayName(),
				account.getPasswordHash(), account.isEnabled(), authorities);
	}

}
