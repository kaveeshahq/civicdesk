package com.civicdesk.shared.tenancy;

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
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Proves that one institution cannot see or touch another institution's records.
 *
 * <p>There are two independent layers and each is tested on its own:
 * <ul>
 * <li>Hibernate limits every query to the current institution.</li>
 * <li>PostgreSQL row-level security refuses other institutions' rows even for SQL that
 * bypasses Hibernate.</li>
 * </ul>
 * The tests use a table that exists only for this purpose. Every real institution-owned
 * table added later must pass the same checks.
 */
@SpringBootTest
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class InstitutionIsolationIT {

	@Autowired
	private InstitutionProbeRepository probes;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private UUID institutionA;

	private UUID institutionB;

	private UUID probeOfA;

	private UUID probeOfB;

	@BeforeEach
	void twoInstitutionsEachWithOneRecord() {
		this.institutionA = TestData.insertInstitution(this.jdbcTemplate, "ACTIVE");
		this.institutionB = TestData.insertInstitution(this.jdbcTemplate, "ACTIVE");
		this.probeOfA = InstitutionContext.call(this.institutionA,
				() -> this.probes.save(new InstitutionProbe("belongs to A")).getId());
		this.probeOfB = InstitutionContext.call(this.institutionB,
				() -> this.probes.save(new InstitutionProbe("belongs to B")).getId());
	}

	// --- normal operation: both layers together -------------------------------------------

	@Test
	void recordIsStampedWithTheInstitutionItWasSavedFor() {
		UUID owner = InstitutionContext.call(this.institutionA,
				() -> this.probes.findById(this.probeOfA).orElseThrow().getInstitutionId());

		assertThat(owner).isEqualTo(this.institutionA);
	}

	@Test
	void listingReturnsOnlyTheCurrentInstitutionsRecords() {
		List<InstitutionProbe> seenByA = InstitutionContext.call(this.institutionA, this.probes::findAll);

		assertThat(seenByA).extracting(InstitutionProbe::getId).containsExactly(this.probeOfA);
	}

	@Test
	void anotherInstitutionsRecordCannotBeLoadedByItsId() {
		boolean found = InstitutionContext.call(this.institutionA, () -> this.probes.findById(this.probeOfB))
			.isPresent();

		assertThat(found).isFalse();
	}

	@Test
	void anotherInstitutionsRecordDoesNotCountAsExisting() {
		boolean exists = InstitutionContext.call(this.institutionA, () -> this.probes.existsById(this.probeOfB));

		assertThat(exists).isFalse();
		assertThat(countSeenBy(this.institutionA)).isEqualTo(1);
	}

	// --- no institution: what a Platform Administrator or a background job sees ------------

	@Test
	void withoutAnInstitutionNothingIsVisible() {
		assertThat(this.probes.findAll()).isEmpty();
		assertThat(this.probes.findById(this.probeOfA)).isEmpty();
		assertThat(this.probes.count()).isZero();
	}

	@Test
	void withoutAnInstitutionNothingCanBeSaved() {
		assertThatThrownBy(() -> this.probes.save(new InstitutionProbe("belongs to nobody")))
			.isInstanceOf(RuntimeException.class);
	}

	// --- the database layer on its own: plain SQL, no Hibernate ----------------------------

	@Test
	void plainSqlSeesOnlyTheCurrentInstitutionsRows() {
		List<UUID> visibleToA = inInstitution(this.institutionA,
				() -> this.jdbcTemplate.queryForList("SELECT id FROM institution_probe", UUID.class));

		assertThat(visibleToA).containsExactly(this.probeOfA);
	}

	@Test
	void plainSqlWithoutAnInstitutionSeesNoRows() {
		assertThat(plainSqlCountWithoutInstitution()).isZero();
	}

	@Test
	void plainSqlCannotChangeAnotherInstitutionsRow() {
		Integer changed = inInstitution(this.institutionA, () -> this.jdbcTemplate
			.update("UPDATE institution_probe SET label = 'taken over' WHERE id = ?", this.probeOfB));

		assertThat(changed).isZero();
		assertThat(labelOf(this.institutionB, this.probeOfB)).isEqualTo("belongs to B");
	}

	@Test
	void plainSqlCannotInsertARowForAnotherInstitution() {
		assertThatThrownBy(() -> inInstitution(this.institutionA,
				() -> this.jdbcTemplate.update("INSERT INTO institution_probe (institution_id, label) VALUES (?, ?)",
						this.institutionB, "planted by A")))
			.rootCause()
			.hasMessageContaining("row-level security");
	}

	@Test
	void plainSqlCannotMoveARowToAnotherInstitution() {
		assertThatThrownBy(() -> inInstitution(this.institutionA,
				() -> this.jdbcTemplate.update("UPDATE institution_probe SET institution_id = ? WHERE id = ?",
						this.institutionB, this.probeOfA)))
			.rootCause()
			.hasMessageContaining("row-level security");
	}

	// --- the Hibernate layer on its own ----------------------------------------------------

	/**
	 * Points the database at institution B while Hibernate still believes it is working for
	 * institution A. The database would hand over B's rows; if Hibernate returns none, its own
	 * filter is doing its job independently of the database.
	 */
	@Test
	void hibernateFiltersQueriesEvenWhenTheDatabaseWouldAllowTheRows() {
		List<InstitutionProbe> seen = inInstitution(this.institutionA, () -> {
			pointDatabaseAt(this.institutionB);
			return this.probes.findAll();
		});

		assertThat(seen).isEmpty();
	}

	@Test
	void hibernateFiltersLoadByIdEvenWhenTheDatabaseWouldAllowTheRow() {
		boolean found = inInstitution(this.institutionA, () -> {
			pointDatabaseAt(this.institutionB);
			return this.probes.findById(this.probeOfB).isPresent();
		});

		assertThat(found).isFalse();
	}

	// --- nothing leaks between pieces of work ----------------------------------------------

	@Test
	void institutionDoesNotCarryOverToTheNextUserOfTheConnection() {
		for (int i = 0; i < 25; i++) {
			assertThat(countSeenBy(this.institutionA)).isEqualTo(1);
			assertThat(plainSqlCountWithoutInstitution()).isZero();
			assertThat(InstitutionContext.current()).isEmpty();
		}
	}

	@Test
	void institutionCannotBeChosenInsideATransaction() {
		assertThatThrownBy(() -> this.transactionTemplate
			.execute((status) -> InstitutionContext.call(this.institutionA, this.probes::count)))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("before the database transaction starts");
	}

	private long countSeenBy(UUID institutionId) {
		return InstitutionContext.call(institutionId, this.probes::count);
	}

	private long plainSqlCountWithoutInstitution() {
		Long count = this.transactionTemplate
			.execute((status) -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM institution_probe", Long.class));
		return count;
	}

	private <T> T inInstitution(UUID institutionId, Supplier<T> work) {
		return InstitutionContext.call(institutionId, () -> this.transactionTemplate.execute((status) -> work.get()));
	}

	private void pointDatabaseAt(UUID institutionId) {
		this.jdbcTemplate.queryForObject("SELECT set_config('app.institution_id', ?, true)", String.class,
				institutionId.toString());
	}

	private String labelOf(UUID institutionId, UUID probeId) {
		return InstitutionContext.call(institutionId, () -> this.probes.findById(probeId).orElseThrow().getLabel());
	}

}
