package com.civicdesk.institution;

import java.util.UUID;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The institution rules are written twice: in Java, and as database constraints that hold
 * even for changes made by hand. These tests fail if the two ever disagree, and check what
 * the application's database account is and is not allowed to do.
 *
 * <p>Each attempt runs in its own transaction that is always rolled back, so nothing these
 * tests try is left behind.
 */
@SpringBootTest
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class InstitutionSchemaIT {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private UUID adminId;

	@BeforeEach
	void setUp() {
		this.adminId = TestData.adminId(this.jdbcTemplate);
	}

	// --- Java and the database agree --------------------------------------------------------

	@Test
	void databaseAcceptsExactlyTheCodesThatJavaAccepts() {
		for (String code : InstitutionCodeTest.VALID) {
			assertThat(InstitutionCode.isValid(code)).as("Java accepts '%s'", code).isTrue();
			assertThat(databaseAcceptsCode(code)).as("database accepts '%s'", code).isTrue();
		}
		for (String code : InstitutionCodeTest.INVALID) {
			assertThat(InstitutionCode.isValid(code)).as("Java accepts '%s'", code).isFalse();
			assertThat(databaseAcceptsCode(code)).as("database accepts '%s'", code).isFalse();
		}
	}

	@Test
	void databaseAllowsExactlyTheStatusChangesThatJavaAllows() {
		UUID institution = TestData.insertInstitution(this.jdbcTemplate, "PENDING");
		for (InstitutionStatus from : InstitutionStatus.values()) {
			for (InstitutionStatus to : InstitutionStatus.values()) {
				boolean accepted = databaseAccepts(() -> this.jdbcTemplate.update("""
						INSERT INTO institution_status_change (institution_id, from_status, to_status, reason, changed_by)
						VALUES (?, ?, ?, 'Checking the rules', ?)
						""", institution, from.name(), to.name(), this.adminId));

				assertThat(accepted).as("%s -> %s", from, to).isEqualTo(from.canTransitionTo(to));
			}
		}
	}

	@Test
	void databaseKnowsEveryStatusAndTypeThatJavaKnows() {
		for (InstitutionStatus status : InstitutionStatus.values()) {
			assertThat(databaseAcceptsInstitution("OTHER", status.name())).as("status %s", status).isTrue();
		}
		for (InstitutionType type : InstitutionType.values()) {
			assertThat(databaseAcceptsInstitution(type.name(), "PENDING")).as("type %s", type).isTrue();
		}
		assertThat(databaseAcceptsInstitution("OTHER", "FROZEN")).isFalse();
		assertThat(databaseAcceptsInstitution("SPACE_AGENCY", "PENDING")).isFalse();
	}

	// --- rules the database holds on its own ------------------------------------------------

	@Test
	void suspendingOrDeactivatingWithoutAReasonIsRefusedByTheDatabase() {
		UUID institution = TestData.insertInstitution(this.jdbcTemplate, "ACTIVE");

		assertThat(databaseAcceptsStatusChange(institution, "ACTIVE", "SUSPENDED", null)).isFalse();
		assertThat(databaseAcceptsStatusChange(institution, "ACTIVE", "SUSPENDED", "   ")).isFalse();
		assertThat(databaseAcceptsStatusChange(institution, "ACTIVE", "DEACTIVATED", null)).isFalse();
		assertThat(databaseAcceptsStatusChange(institution, "ACTIVE", "SUSPENDED", "Annual audit")).isTrue();
		// Activating and reinstating need no explanation.
		assertThat(databaseAcceptsStatusChange(institution, "SUSPENDED", "ACTIVE", null)).isTrue();
	}

	@Test
	void noInstitutionCanHaveTheIdThatMeansNoInstitution() {
		assertThat(databaseAccepts(() -> this.jdbcTemplate.update("""
				INSERT INTO institution (id, code, name, institution_type, created_by, updated_by)
				VALUES ('00000000-0000-0000-0000-000000000000', ?, 'Nobody', 'OTHER', ?, ?)
				""", TestData.uniqueInstitutionCode(), this.adminId, this.adminId))).isFalse();
	}

	@Test
	void anInstitutionMustNameWhoCreatedIt() {
		assertThat(databaseAccepts(() -> this.jdbcTemplate.update(
				"INSERT INTO institution (code, name, institution_type) VALUES (?, 'No creator', 'OTHER')",
				TestData.uniqueInstitutionCode())))
			.isFalse();
	}

	@Test
	void anAccountCanHoldOnlyOneActivePlatformAdminGrant() {
		assertThat(databaseAccepts(() -> this.jdbcTemplate
			.update("INSERT INTO platform_admin (user_id, granted_by) VALUES (?, ?)", this.adminId, this.adminId)))
			.isFalse();
	}

	// --- what the application's database account may do -------------------------------------

	@Test
	void applicationCannotDeleteAnything() {
		for (String table : new String[] { "institution", "institution_status_change", "user_account",
				"platform_admin" }) {
			assertThatThrownBy(() -> this.jdbcTemplate.update("DELETE FROM " + table)).as("DELETE FROM %s", table)
				.rootCause()
				.hasMessageContaining("permission denied");
		}
	}

	@Test
	void applicationCannotRewriteStatusHistory() {
		assertThatThrownBy(() -> this.jdbcTemplate.update("UPDATE institution_status_change SET reason = 'rewritten'"))
			.rootCause()
			.hasMessageContaining("permission denied");
	}

	private boolean databaseAcceptsCode(String code) {
		return databaseAccepts(() -> this.jdbcTemplate.update("""
				INSERT INTO institution (code, name, institution_type, created_by, updated_by)
				VALUES (?, 'Checking the rules', 'OTHER', ?, ?)
				""", code, this.adminId, this.adminId));
	}

	private boolean databaseAcceptsInstitution(String type, String status) {
		return databaseAccepts(() -> this.jdbcTemplate.update("""
				INSERT INTO institution (code, name, institution_type, status, created_by, updated_by)
				VALUES (?, 'Checking the rules', ?, ?, ?, ?)
				""", TestData.uniqueInstitutionCode(), type, status, this.adminId, this.adminId));
	}

	private boolean databaseAcceptsStatusChange(UUID institution, String from, String to, String reason) {
		return databaseAccepts(() -> this.jdbcTemplate.update("""
				INSERT INTO institution_status_change (institution_id, from_status, to_status, reason, changed_by)
				VALUES (?, ?, ?, ?, ?)
				""", institution, from, to, reason, this.adminId));
	}

	/** Tries a statement in a transaction that is always rolled back, and reports whether it was accepted. */
	private boolean databaseAccepts(Runnable statement) {
		try {
			this.transactionTemplate.executeWithoutResult((status) -> {
				status.setRollbackOnly();
				statement.run();
			});
			return true;
		}
		catch (DataAccessException ex) {
			return false;
		}
	}

}
