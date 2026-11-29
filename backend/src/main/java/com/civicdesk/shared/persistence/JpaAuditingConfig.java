package com.civicdesk.shared.persistence;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import com.civicdesk.shared.security.AuthenticatedUser;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Fills in "who" and "when" on saved records automatically, so that no business code has to
 * remember to.
 */
@Configuration(proxyBeanMethods = false)
@EnableJpaAuditing(auditorAwareRef = "auditorAware", dateTimeProviderRef = "auditingDateTimeProvider")
class JpaAuditingConfig {

	/**
	 * The signed-in user, or nobody when the system itself is acting (for example at startup).
	 * Tables that must always name a person declare the column NOT NULL, so a missing user
	 * fails loudly there instead of saving an anonymous change.
	 */
	@Bean
	AuditorAware<UUID> auditorAware() {
		return () -> {
			Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
			if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user) {
				return Optional.of(user.userId());
			}
			return Optional.empty();
		};
	}

	/**
	 * PostgreSQL stores timestamps to the microsecond. Cutting the clock to the same precision
	 * means a value read back from the database equals the value that was saved.
	 */
	@Bean
	DateTimeProvider auditingDateTimeProvider() {
		return () -> Optional.of(Instant.now().truncatedTo(ChronoUnit.MICROS));
	}

}
