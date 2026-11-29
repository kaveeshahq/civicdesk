package com.civicdesk.shared.tenancy;

import java.util.Map;
import java.util.UUID;

import org.hibernate.cfg.MultiTenancySettings;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;

import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.stereotype.Component;

/**
 * Tells Hibernate which institution to limit queries to, by reading {@link InstitutionContext}.
 *
 * <p>When no institution is set, it answers with an id that matches no data. There is no
 * "see everything" mode: Hibernate's root-tenant feature is deliberately left unused, so not
 * even a Platform Administrator can read across institutions through the application.
 */
@Component
class CurrentInstitutionResolver implements CurrentTenantIdentifierResolver<UUID>, HibernatePropertiesCustomizer {

	@Override
	public UUID resolveCurrentTenantIdentifier() {
		return InstitutionContext.current().orElse(InstitutionContext.NO_INSTITUTION);
	}

	/** Makes Hibernate fail if a database session is ever reused under a different institution. */
	@Override
	public boolean validateExistingCurrentSessions() {
		return true;
	}

	@Override
	public void customize(Map<String, Object> hibernateProperties) {
		hibernateProperties.put(MultiTenancySettings.MULTI_TENANT_IDENTIFIER_RESOLVER, this);
	}

}
