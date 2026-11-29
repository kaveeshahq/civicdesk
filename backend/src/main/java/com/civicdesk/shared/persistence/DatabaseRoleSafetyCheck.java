package com.civicdesk.shared.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Refuses to start the application if it is connected to PostgreSQL with too much power.
 *
 * <p>Institution isolation relies on the database enforcing row-level security against the
 * account the application uses. PostgreSQL skips row-level security for superusers, for roles
 * with {@code BYPASSRLS}, and for the owner of a table. If the application ever connected as
 * one of those, isolation would be switched off without any visible symptom, so this check
 * turns that mistake into a startup failure.
 *
 * <p>Migrations run through a separate owner account ({@code spring.flyway.user}); only that
 * account may own tables.
 *
 * <p>The check runs once all beans exist but before the web server starts listening, so an
 * unsafe configuration never serves a single request.
 */
@Component
class DatabaseRoleSafetyCheck implements SmartInitializingSingleton {

	private static final Logger log = LoggerFactory.getLogger(DatabaseRoleSafetyCheck.class);

	private final JdbcTemplate jdbcTemplate;

	DatabaseRoleSafetyCheck(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Override
	public void afterSingletonsInstantiated() {
		RoleFacts facts = this.jdbcTemplate.queryForObject("""
				SELECT current_user AS role_name,
				       r.rolsuper,
				       r.rolbypassrls,
				       (SELECT count(*) FROM pg_tables t
				         WHERE t.tableowner = current_user
				           AND t.schemaname NOT IN ('pg_catalog', 'information_schema')) AS owned_tables
				  FROM pg_roles r
				 WHERE r.rolname = current_user
				""", (rs, rowNum) -> new RoleFacts(rs.getString("role_name"), rs.getBoolean("rolsuper"),
				rs.getBoolean("rolbypassrls"), rs.getLong("owned_tables")));
		verify(facts);
		log.info("Database role check passed: connected as '{}' (not superuser, no BYPASSRLS, owns no tables)",
				facts.roleName());
	}

	static void verify(RoleFacts facts) {
		if (facts == null) {
			throw new IllegalStateException("Could not determine the database role the application is connected as.");
		}
		if (facts.superuser()) {
			throw unsafe(facts, "is a superuser");
		}
		if (facts.bypassRls()) {
			throw unsafe(facts, "has BYPASSRLS");
		}
		if (facts.ownedTables() > 0) {
			throw unsafe(facts, "owns " + facts.ownedTables() + " table(s)");
		}
	}

	private static IllegalStateException unsafe(RoleFacts facts, String reason) {
		return new IllegalStateException("Refusing to start: database role '" + facts.roleName() + "' " + reason
				+ ", which would bypass row-level security. Connect the application with the restricted"
				+ " application role and run migrations with the owner role (spring.flyway.user).");
	}

	record RoleFacts(String roleName, boolean superuser, boolean bypassRls, long ownedTables) {
	}

}
