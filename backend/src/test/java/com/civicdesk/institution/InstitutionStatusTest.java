package com.civicdesk.institution;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static com.civicdesk.institution.InstitutionStatus.ACTIVE;
import static com.civicdesk.institution.InstitutionStatus.DEACTIVATED;
import static com.civicdesk.institution.InstitutionStatus.PENDING;
import static com.civicdesk.institution.InstitutionStatus.SUSPENDED;
import static org.assertj.core.api.Assertions.assertThat;

class InstitutionStatusTest {

	/** The complete lifecycle, written out independently of the code under test. */
	private static final Map<InstitutionStatus, Set<InstitutionStatus>> ALLOWED = Map.of(
			PENDING, Set.of(ACTIVE, DEACTIVATED),
			ACTIVE, Set.of(SUSPENDED, DEACTIVATED),
			SUSPENDED, Set.of(ACTIVE, DEACTIVATED),
			DEACTIVATED, Set.of());

	@Test
	void everyPairOfStatusesIsAllowedOrRefusedExactlyAsTheLifecycleSays() {
		for (InstitutionStatus from : InstitutionStatus.values()) {
			for (InstitutionStatus to : InstitutionStatus.values()) {
				assertThat(from.canTransitionTo(to)).as("%s -> %s", from, to)
					.isEqualTo(ALLOWED.get(from).contains(to));
			}
		}
	}

	@Test
	void deactivationIsPermanent() {
		for (InstitutionStatus to : InstitutionStatus.values()) {
			assertThat(DEACTIVATED.canTransitionTo(to)).as("DEACTIVATED -> %s", to).isFalse();
		}
	}

	@Test
	void noStatusCanTransitionToItself() {
		for (InstitutionStatus status : InstitutionStatus.values()) {
			assertThat(status.canTransitionTo(status)).as("%s -> %s", status, status).isFalse();
		}
	}

	@Test
	void nothingReturnsToPending() {
		for (InstitutionStatus from : InstitutionStatus.values()) {
			assertThat(from.canTransitionTo(PENDING)).as("%s -> PENDING", from).isFalse();
		}
	}

}
