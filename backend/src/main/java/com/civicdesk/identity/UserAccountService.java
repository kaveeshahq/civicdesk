package com.civicdesk.identity;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class UserAccountService implements UserAccounts {

	private final UserAccountRepository accounts;

	private final PlatformAdminGrantRepository grants;

	private final PasswordEncoder passwordEncoder;

	UserAccountService(UserAccountRepository accounts, PlatformAdminGrantRepository grants,
			PasswordEncoder passwordEncoder) {
		this.accounts = accounts;
		this.grants = grants;
		this.passwordEncoder = passwordEncoder;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<UserRef> findByEmail(String email) {
		return this.accounts.findByEmail(UserAccount.normalizeEmail(email)).map(UserAccountService::toRef);
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<UserRef> findById(UUID userId) {
		return this.accounts.findById(userId).map(UserAccountService::toRef);
	}

	@Override
	@Transactional(readOnly = true)
	public Map<UUID, UserRef> findByIds(Collection<UUID> userIds) {
		return this.accounts.findAllById(userIds)
			.stream()
			.map(UserAccountService::toRef)
			.collect(Collectors.toMap(UserRef::id, Function.identity()));
	}

	@Override
	@Transactional
	public UserRef createInvited(String email, String displayName) {
		return toRef(this.accounts.saveAndFlush(UserAccount.create(email, displayName, null)));
	}

	@Override
	@Transactional
	public void setInitialPassword(UUID userId, String password) {
		if (password == null || password.length() < MINIMUM_PASSWORD_LENGTH
				|| password.length() > MAXIMUM_PASSWORD_LENGTH) {
			throw new IllegalArgumentException("The password must be " + MINIMUM_PASSWORD_LENGTH + " to "
					+ MAXIMUM_PASSWORD_LENGTH + " characters long.");
		}
		UserAccount account = this.accounts.findById(userId)
			.orElseThrow(() -> new IllegalStateException("No account has the id " + userId));
		account.setInitialPassword(this.passwordEncoder.encode(password));
	}

	@Override
	@Transactional(readOnly = true)
	public boolean isPlatformAdministrator(UUID userId) {
		return this.grants.existsByUserIdAndRevokedAtIsNull(userId);
	}

	private static UserRef toRef(UserAccount account) {
		return new UserRef(account.getId(), account.getEmail(), account.getDisplayName(),
				account.getPasswordHash() != null, account.isEnabled());
	}

}
