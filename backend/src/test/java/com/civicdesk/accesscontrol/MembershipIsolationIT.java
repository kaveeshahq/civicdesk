package com.civicdesk.accesscontrol;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Membership data is the first real institution-owned data, and it says who works where.
 * These tests use plain SQL, bypassing the application's own filtering, to prove that the
 * database itself keeps it apart.
 *
 * <p>The setup: Asha is a member of institutions A and B, Bandula of A only.
 */
@SpringBootTest
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class MembershipIsolationIT {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private InstitutionMembershipRepository memberships;

	private UUID institutionA;

	private UUID institutionB;

	private UUID asha;

	private UUID bandula;

	private UUID ashaInA;

	private UUID ashaInB;

	private UUID bandulaInA;

	@BeforeEach
	void setUp() {
		this.institutionA = TestData.insertInstitution(this.jdbcTemplate, "ACTIVE");
		this.institutionB = TestData.insertInstitution(this.jdbcTemplate, "ACTIVE");
		String ashaEmail = TestData.insertAccount(this.jdbcTemplate, this.passwordEncoder, true);
		String bandulaEmail = TestData.insertAccount(this.jdbcTemplate, this.passwordEncoder, true);
		this.asha = TestData.userId(this.jdbcTemplate, ashaEmail);
		this.bandula = TestData.userId(this.jdbcTemplate, bandulaEmail);
		this.ashaInA = TestData.insertActiveMember(this.jdbcTemplate, this.transactionTemplate, this.institutionA,
				ashaEmail, "INSTITUTION_ADMIN");
		this.ashaInB = TestData.insertActiveMember(this.jdbcTemplate, this.transactionTemplate, this.institutionB,
				ashaEmail, "STAFF");
		this.bandulaInA = TestData.insertActiveMember(this.jdbcTemplate, this.transactionTemplate, this.institutionA,
				bandulaEmail, "STAFF");
	}

	// --- inside an institution --------------------------------------------------------------

	@Test
	void anInstitutionSeesItsOwnMembershipsAndRolesOnly() {
		List<UUID> membershipsSeenByB = inInstitution(this.institutionB,
				() -> this.jdbcTemplate.queryForList("SELECT id FROM institution_membership", UUID.class));
		List<UUID> rolesSeenByB = inInstitution(this.institutionB, () -> this.jdbcTemplate
			.queryForList("SELECT membership_id FROM institution_membership_role", UUID.class));

		assertThat(membershipsSeenByB).containsExactly(this.ashaInB);
		assertThat(rolesSeenByB).containsExactly(this.ashaInB);
	}

	@Test
	void anInstitutionCannotChangeAnotherInstitutionsMemberships() {
		Integer changed = inInstitution(this.institutionB, () -> this.jdbcTemplate
			.update("UPDATE institution_membership SET status = 'REMOVED' WHERE id = ?", this.bandulaInA));

		assertThat(changed).isZero();
		assertThat(statusOf(this.institutionA, this.bandulaInA)).isEqualTo("ACTIVE");
	}

	@Test
	void anInstitutionCannotGiveItselfARoleInAnotherInstitution() {
		UUID admin = TestData.adminId(this.jdbcTemplate);

		// Claiming the row belongs to the other institution is refused by row-level security.
		assertThatThrownBy(() -> inInstitution(this.institutionB, () -> this.jdbcTemplate.update("""
				INSERT INTO institution_membership_role (institution_id, membership_id, role_code, created_by, updated_by)
				VALUES (?, ?, 'INSTITUTION_ADMIN', ?, ?)
				""", this.institutionA, this.bandulaInA, admin, admin))).rootCause()
			.hasMessageContaining("row-level security");

		// Labelling it as its own institution but pointing at the other's membership is
		// refused by the two-column foreign key.
		assertThatThrownBy(() -> inInstitution(this.institutionB, () -> this.jdbcTemplate.update("""
				INSERT INTO institution_membership_role (institution_id, membership_id, role_code, created_by, updated_by)
				VALUES (?, ?, 'INSTITUTION_ADMIN', ?, ?)
				""", this.institutionB, this.bandulaInA, admin, admin))).rootCause()
			.hasMessageContaining("fk_membership_role_membership");
	}

	// --- a signed-in person, with no institution chosen ---------------------------------------

	@Test
	void aPersonCanReadTheirOwnMembershipsAcrossInstitutionsAndNobodyElses() {
		List<UUID> seenByAsha = asUser(this.asha,
				() -> this.jdbcTemplate.queryForList("SELECT id FROM institution_membership", UUID.class));
		List<UUID> seenByBandula = asUser(this.bandula,
				() -> this.jdbcTemplate.queryForList("SELECT id FROM institution_membership", UUID.class));

		assertThat(seenByAsha).containsExactlyInAnyOrder(this.ashaInA, this.ashaInB);
		assertThat(seenByBandula).containsExactly(this.bandulaInA);
	}

	/** Reading your own membership is allowed; promoting or reinstating yourself is not. */
	@Test
	void aPersonCannotChangeTheirOwnMembershipOrRoles() {
		UUID admin = TestData.adminId(this.jdbcTemplate);

		Integer changed = asUser(this.bandula, () -> this.jdbcTemplate
			.update("UPDATE institution_membership SET status = 'SUSPENDED' WHERE id = ?", this.bandulaInA));
		assertThat(changed).isZero();

		assertThatThrownBy(() -> asUser(this.bandula, () -> this.jdbcTemplate.update("""
				INSERT INTO institution_membership_role (institution_id, membership_id, role_code, created_by, updated_by)
				VALUES (?, ?, 'INSTITUTION_ADMIN', ?, ?)
				""", this.institutionA, this.bandulaInA, admin, admin))).rootCause()
			.hasMessageContaining("row-level security");

		// Roles are not readable at all without an institution, not even one's own.
		Long rolesVisible = asUser(this.bandula,
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM institution_membership_role", Long.class));
		assertThat(rolesVisible).isZero();
	}

	// --- nobody -----------------------------------------------------------------------------

	@Test
	void withNoInstitutionAndNoSignedInPersonNothingIsVisible() {
		Long membershipsVisible = this.transactionTemplate.execute((status) -> this.jdbcTemplate
			.queryForObject("SELECT count(*) FROM institution_membership", Long.class));
		Long rolesVisible = this.transactionTemplate.execute((status) -> this.jdbcTemplate
			.queryForObject("SELECT count(*) FROM institution_membership_role", Long.class));

		assertThat(membershipsVisible).isZero();
		assertThat(rolesVisible).isZero();
	}

	// --- the application's own filter ---------------------------------------------------------

	@Test
	void theApplicationLooksUpMembershipsWithinTheCurrentInstitutionOnly() {
		// Asha belongs to both institutions; each sees only its own record of her.
		UUID foundInA = TestData.inInstitution(this.transactionTemplate, this.institutionA,
				() -> this.memberships.findByUserId(this.asha).orElseThrow().getId());
		UUID foundInB = TestData.inInstitution(this.transactionTemplate, this.institutionB,
				() -> this.memberships.findByUserId(this.asha).orElseThrow().getId());
		boolean bandulaFoundInB = TestData.inInstitution(this.transactionTemplate, this.institutionB,
				() -> this.memberships.findByUserId(this.bandula).isPresent());

		assertThat(foundInA).isEqualTo(this.ashaInA);
		assertThat(foundInB).isEqualTo(this.ashaInB);
		assertThat(bandulaFoundInB).isFalse();
		assertThat(this.memberships.findByUserId(this.asha)).isEmpty();
	}

	private <T> T inInstitution(UUID institutionId, Supplier<T> work) {
		return TestData.inInstitution(this.transactionTemplate, institutionId, work);
	}

	/** Runs plain SQL as the database sees a signed-in person who has not chosen an institution. */
	private <T> T asUser(UUID userId, Supplier<T> work) {
		return this.transactionTemplate.execute((status) -> {
			this.jdbcTemplate.queryForObject("SELECT set_config('app.user_id', ?, true)", String.class,
					userId.toString());
			return work.get();
		});
	}

	private String statusOf(UUID institutionId, UUID membershipId) {
		return inInstitution(institutionId, () -> this.jdbcTemplate
			.queryForObject("SELECT status FROM institution_membership WHERE id = ?", String.class, membershipId));
	}

}
