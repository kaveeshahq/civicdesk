package com.civicdesk.shared.tenancy;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.civicdesk.PostgresTestDatabase;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Inspects the database itself and fails if any institution-owned table was created without
 * the protections described in migration {@code V0003}. This is what stops a future table
 * from quietly being left outside institution isolation.
 */
@SpringBootTest
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class InstitutionTableConventionIT {

	/**
	 * Tables that have an {@code institution_id} column but belong to the platform, not to an
	 * institution. Adding a table here removes it from isolation, so each entry needs a reason.
	 */
	private static final Set<String> PLATFORM_OWNED = Set.of(
			// The status history of the institution registry itself, managed by Platform Administrators.
			"institution_status_change");

	/**
	 * Institution-owned tables that have no {@code id} column because nothing ever refers to
	 * their rows. They are fully isolated like any other; only the {@code (institution_id, id)}
	 * key, which exists for other tables to point at, does not apply.
	 */
	private static final Set<String> WITHOUT_ID = Set.of(
			// One counter per institution and year, keyed by exactly those two columns.
			"service_case_number",
			// One counter per institution, direction and year, keyed by exactly those columns.
			"letter_register_number",
			// One counter per institution and year, keyed by exactly those two columns.
			"equipment_transfer_number",
			// One counter per institution, keyed by exactly that column.
			"asset_number",
			// One counter per institution and year, keyed by exactly those two columns.
			"incident_number", "problem_number", "procurement_request_number");

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void everyInstitutionOwnedTableIsProtected() {
		List<Map<String, Object>> tables = this.jdbcTemplate.queryForList("""
				SELECT c.relname AS table_name,
				       c.relrowsecurity AS row_security_enabled,
				       EXISTS (SELECT 1 FROM pg_policy p WHERE p.polrelid = c.oid) AS has_policy,
				       EXISTS (SELECT 1
				                 FROM pg_constraint k
				                WHERE k.conrelid = c.oid
				                  AND k.contype = 'u'
				                  AND (SELECT array_agg(a.attname::text ORDER BY a.attname::text)
				                         FROM pg_attribute a
				                        WHERE a.attrelid = c.oid
				                          AND a.attnum = ANY (k.conkey)) = ARRAY['id', 'institution_id']
				              ) AS has_institution_and_id_key,
				       EXISTS (SELECT 1
				                 FROM pg_attribute a
				                WHERE a.attrelid = c.oid
				                  AND a.attname = 'institution_id'
				                  AND a.attnotnull) AS institution_is_required
				  FROM pg_class c
				  JOIN pg_namespace n ON n.oid = c.relnamespace
				 WHERE n.nspname = 'public'
				   AND c.relkind = 'r'
				   AND EXISTS (SELECT 1
				                 FROM pg_attribute a
				                WHERE a.attrelid = c.oid
				                  AND a.attname = 'institution_id'
				                  AND NOT a.attisdropped)
				 ORDER BY c.relname
				""");

		List<Map<String, Object>> institutionOwned = tables.stream()
			.filter((table) -> !PLATFORM_OWNED.contains((String) table.get("table_name")))
			.toList();

		// Guards against this test passing only because it found nothing to check.
		assertThat(institutionOwned).extracting((table) -> table.get("table_name")).contains("institution_probe");

		for (Map<String, Object> table : institutionOwned) {
			String name = (String) table.get("table_name");
			assertThat(table.get("institution_is_required")).as("%s.institution_id is NOT NULL", name).isEqualTo(true);
			assertThat(table.get("row_security_enabled")).as("%s has row-level security enabled", name)
				.isEqualTo(true);
			assertThat(table.get("has_policy")).as("%s has a row-level security policy", name).isEqualTo(true);
			if (!WITHOUT_ID.contains(name)) {
				assertThat(table.get("has_institution_and_id_key")).as("%s has UNIQUE (institution_id, id)", name)
					.isEqualTo(true);
			}
		}
	}

	@Test
	void applicationAccountHasNoDeleteOrTruncateRightsOnAnyTable() {
		List<String> destructiveGrants = this.jdbcTemplate.queryForList("""
				SELECT table_name || ': ' || privilege_type
				  FROM information_schema.role_table_grants
				 WHERE grantee = current_user
				   AND table_schema = 'public'
				   AND privilege_type IN ('DELETE', 'TRUNCATE')
				""", String.class);

		assertThat(destructiveGrants).isEmpty();
	}

	@Test
	void applicationAccountCannotCreateTables() {
		Boolean canCreate = this.jdbcTemplate
			.queryForObject("SELECT has_schema_privilege(current_user, 'public', 'CREATE')", Boolean.class);

		assertThat(canCreate).isFalse();
	}

}
