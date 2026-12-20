package com.civicdesk.asset;

import java.time.LocalDate;
import java.util.UUID;

import com.civicdesk.shared.error.DomainException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Who can hold an asset, and what a period of holding it must say. */
class AssetAssignmentTest {

	private static final LocalDate GIVEN = LocalDate.of(2026, 11, 2);

	private static final UUID ASSET = UUID.randomUUID();

	private static final UUID SUNIL = UUID.randomUUID();

	private static final UUID FINANCE = UUID.randomUUID();

	private static final UUID STORE_KEEPER = UUID.randomUUID();

	private static void assertRefused(ThrowingCallable attempt, String code) {
		assertThatThrownBy(attempt).isInstanceOfSatisfying(DomainException.class,
				(ex) -> assertThat(ex.code()).isEqualTo(code));
	}

	@Test
	void anAssetIsHeldByAPersonADepartmentOrBoth() {
		new AssetHolder(SUNIL, null, null).requireSomebody();
		new AssetHolder(null, "K. Perera (driver)", null).requireSomebody();
		new AssetHolder(null, null, FINANCE).requireSomebody();
		new AssetHolder(SUNIL, null, FINANCE).requireSomebody();
		new AssetHolder(null, "K. Perera (driver)", FINANCE).requireSomebody();

		assertThat(new AssetHolder(SUNIL, null, null).hasPerson()).isTrue();
		assertThat(new AssetHolder(null, "K. Perera", null).hasPerson()).isTrue();
		assertThat(new AssetHolder(null, null, FINANCE).hasPerson()).isFalse();
	}

	@Test
	void somebodyMustHoldItAndThePersonIsNamedOneWayOnly() {
		assertRefused(() -> new AssetHolder(null, null, null).requireSomebody(), "asset.holder-required");
		assertRefused(() -> new AssetHolder(null, "   ", null).requireSomebody(), "asset.holder-required");
		assertRefused(() -> new AssetHolder(SUNIL, "Sunil Fernando", null).requireSomebody(),
				"asset.holder-ambiguous");
		assertRefused(() -> new AssetHolder(SUNIL, "Sunil Fernando", FINANCE).requireSomebody(),
				"asset.holder-ambiguous");
	}

	@Test
	void aNameInWordsIsTidiedSoTheSameHolderIsRecognisedAgain() {
		assertThat(new AssetHolder(null, "  K. Perera ", FINANCE)).isEqualTo(new AssetHolder(null, "K. Perera", FINANCE));
		assertThat(new AssetHolder(null, "", FINANCE)).isEqualTo(new AssetHolder(null, null, FINANCE));
	}

	@Test
	void aPeriodStartsWithWhoHoldsTheAssetFromWhenAndWhoRecordedIt() {
		AssetAssignment period = AssetAssignment.start(ASSET, new AssetHolder(SUNIL, null, FINANCE), GIVEN,
				"  For the new accounts clerk. ", STORE_KEEPER);

		assertThat(period.getAssetId()).isEqualTo(ASSET);
		assertThat(period.getHolder()).isEqualTo(new AssetHolder(SUNIL, null, FINANCE));
		assertThat(period.getAssignedOn()).isEqualTo(GIVEN);
		assertThat(period.getAssignedBy()).isEqualTo(STORE_KEEPER);
		assertThat(period.getNote()).isEqualTo("For the new accounts clerk.");
		assertThat(period.isCurrent()).isTrue();
		assertThat(period.getEndedOn()).isNull();
		assertThat(period.getEndedBy()).isNull();
	}

	@Test
	void aPeriodIsNotStartedForNobodyOrWithoutItsDay() {
		assertRefused(() -> AssetAssignment.start(ASSET, new AssetHolder(null, null, null), GIVEN, null, STORE_KEEPER),
				"asset.holder-required");
		assertThatThrownBy(
				() -> AssetAssignment.start(ASSET, new AssetHolder(SUNIL, null, null), null, null, STORE_KEEPER))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AssetAssignment.start(ASSET, new AssetHolder(SUNIL, null, null), GIVEN, null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(
				() -> AssetAssignment.start(null, new AssetHolder(SUNIL, null, null), GIVEN, null, STORE_KEEPER))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void aPeriodEndsOnceOnOrAfterTheDayItStarted() {
		AssetAssignment period = AssetAssignment.start(ASSET, new AssetHolder(null, "K. Perera", null), GIVEN, null,
				STORE_KEEPER);
		UUID officer = UUID.randomUUID();

		assertRefused(() -> period.end(GIVEN.minusDays(1), officer), "asset.ended-before-assigned");
		assertThat(period.isCurrent()).isTrue();

		// Given out and taken back on the same day is a short period, not a mistake.
		period.end(GIVEN, officer);

		assertThat(period.isCurrent()).isFalse();
		assertThat(period.getEndedOn()).isEqualTo(GIVEN);
		assertThat(period.getEndedBy()).isEqualTo(officer);
		assertThatThrownBy(() -> period.end(GIVEN.plusDays(1), officer)).isInstanceOf(IllegalStateException.class);
		assertThat(period.getEndedOn()).isEqualTo(GIVEN);
	}

}
