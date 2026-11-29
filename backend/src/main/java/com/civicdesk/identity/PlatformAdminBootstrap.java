package com.civicdesk.identity;

import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

/**
 * Creates the first Platform Administrator when the application starts on an empty system.
 *
 * <p>Somebody has to be able to sign in before anybody can be given access, so the first
 * administrator comes from the environment rather than from the API. This happens only while
 * no administrator grant has ever existed. Once one has, the configured credentials are
 * ignored for good: revoking the last administrator does not let an old password left in the
 * environment bring one back.
 */
@Component
@EnableConfigurationProperties(BootstrapPlatformAdminProperties.class)
class PlatformAdminBootstrap implements ApplicationRunner {

	static final int MINIMUM_PASSWORD_LENGTH = 12;

	private static final Pattern PLAUSIBLE_EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

	private static final Logger log = LoggerFactory.getLogger(PlatformAdminBootstrap.class);

	private final BootstrapPlatformAdminProperties properties;

	private final UserAccountRepository accounts;

	private final PlatformAdminGrantRepository grants;

	private final PasswordEncoder passwordEncoder;

	private final TransactionTemplate transactionTemplate;

	PlatformAdminBootstrap(BootstrapPlatformAdminProperties properties, UserAccountRepository accounts,
			PlatformAdminGrantRepository grants, PasswordEncoder passwordEncoder,
			TransactionTemplate transactionTemplate) {
		this.properties = properties;
		this.accounts = accounts;
		this.grants = grants;
		this.passwordEncoder = passwordEncoder;
		this.transactionTemplate = transactionTemplate;
	}

	@Override
	public void run(ApplicationArguments args) {
		// Revoked grants are counted too: "has there ever been an administrator".
		if (this.grants.count() > 0) {
			if (this.properties.isProvided()) {
				log.warn("A Platform Administrator already exists, so the bootstrap credentials were ignored."
						+ " Remove CIVICDESK_BOOTSTRAP_PLATFORM_ADMIN_EMAIL and _PASSWORD from the environment.");
			}
			return;
		}
		if (!this.properties.isProvided()) {
			log.warn("No Platform Administrator exists and none is configured, so nobody can sign in."
					+ " Set CIVICDESK_BOOTSTRAP_PLATFORM_ADMIN_EMAIL and _PASSWORD and restart.");
			return;
		}
		validate();
		this.transactionTemplate.executeWithoutResult((status) -> createFirstAdministrator());
		log.info("Created the first Platform Administrator ({}). Now remove"
				+ " CIVICDESK_BOOTSTRAP_PLATFORM_ADMIN_EMAIL and _PASSWORD from the environment.",
				UserAccount.normalizeEmail(this.properties.email()));
	}

	private void validate() {
		if (!StringUtils.hasText(this.properties.email())
				|| !PLAUSIBLE_EMAIL.matcher(this.properties.email().strip()).matches()) {
			throw new IllegalStateException("CIVICDESK_BOOTSTRAP_PLATFORM_ADMIN_EMAIL must be a valid email address.");
		}
		if (this.properties.password() == null || this.properties.password().length() < MINIMUM_PASSWORD_LENGTH) {
			throw new IllegalStateException("CIVICDESK_BOOTSTRAP_PLATFORM_ADMIN_PASSWORD must be at least "
					+ MINIMUM_PASSWORD_LENGTH + " characters long.");
		}
	}

	private void createFirstAdministrator() {
		String email = UserAccount.normalizeEmail(this.properties.email());
		if (this.accounts.findByEmail(email).isPresent()) {
			// An existing account is never silently promoted or given a new password.
			throw new IllegalStateException("Cannot create the first Platform Administrator: an account with email "
					+ email + " already exists.");
		}
		UserAccount account = this.accounts.save(UserAccount.create(email, this.properties.displayName(),
				this.passwordEncoder.encode(this.properties.password())));
		this.grants.save(PlatformAdminGrant.to(account.getId(), null));
	}

}
