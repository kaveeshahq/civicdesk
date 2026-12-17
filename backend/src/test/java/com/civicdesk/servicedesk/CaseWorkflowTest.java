package com.civicdesk.servicedesk;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.civicdesk.shared.error.ConflictException;
import org.junit.jupiter.api.Test;

import static com.civicdesk.servicedesk.CaseStatus.AWAITING_APPROVAL;
import static com.civicdesk.servicedesk.CaseStatus.AWAITING_TRANSFER;
import static com.civicdesk.servicedesk.CaseStatus.CANCELLED;
import static com.civicdesk.servicedesk.CaseStatus.CLOSED;
import static com.civicdesk.servicedesk.CaseStatus.DISPATCHED;
import static com.civicdesk.servicedesk.CaseStatus.IN_PROGRESS;
import static com.civicdesk.servicedesk.CaseStatus.LETTER_PREPARED;
import static com.civicdesk.servicedesk.CaseStatus.RECEIVED;
import static com.civicdesk.servicedesk.CaseStatus.REPAIRING;
import static com.civicdesk.servicedesk.CaseStatus.REPORTED;
import static com.civicdesk.servicedesk.CaseStatus.RESOLVED;
import static com.civicdesk.servicedesk.CaseStatus.RETURNED;
import static com.civicdesk.servicedesk.CaseStatus.UNDER_INSPECTION;
import static com.civicdesk.servicedesk.CaseStatus.WAITING;
import static com.civicdesk.servicedesk.CaseType.EQUIPMENT_REPAIR;
import static com.civicdesk.servicedesk.CaseType.SERVICE_REQUEST;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The stage rules, checked against tables written out here independently of the code under
 * test. Every pair of stages is covered, so a rule added or lost by accident shows up.
 */
class CaseWorkflowTest {

	private static final Map<CaseStatus, Set<CaseStatus>> SERVICE_REQUEST_MOVES = Map.of(
			REPORTED, Set.of(IN_PROGRESS, CANCELLED),
			IN_PROGRESS, Set.of(WAITING, RESOLVED, CANCELLED),
			WAITING, Set.of(IN_PROGRESS, RESOLVED, CANCELLED),
			RESOLVED, Set.of(CLOSED, IN_PROGRESS));

	/** For equipment that is being repaired where it is. */
	private static final Map<CaseStatus, Set<CaseStatus>> ON_SITE_REPAIR_MOVES = Map.of(
			REPORTED, Set.of(LETTER_PREPARED, UNDER_INSPECTION, CANCELLED),
			LETTER_PREPARED, Set.of(AWAITING_TRANSFER, CANCELLED),
			AWAITING_TRANSFER, Set.of(DISPATCHED, CANCELLED),
			UNDER_INSPECTION, Set.of(AWAITING_APPROVAL, REPAIRING, CLOSED),
			AWAITING_APPROVAL, Set.of(REPAIRING, CLOSED),
			REPAIRING, Set.of(CLOSED));

	/** For equipment that has been sent away. */
	private static final Map<CaseStatus, Set<CaseStatus>> DISPATCHED_REPAIR_MOVES = Map.of(
			DISPATCHED, Set.of(RECEIVED),
			RECEIVED, Set.of(UNDER_INSPECTION),
			UNDER_INSPECTION, Set.of(AWAITING_APPROVAL, REPAIRING, RETURNED),
			AWAITING_APPROVAL, Set.of(REPAIRING, RETURNED),
			REPAIRING, Set.of(RETURNED),
			RETURNED, Set.of(CLOSED));

	private static void assertMatches(CaseType type, boolean dispatched, Map<CaseStatus, Set<CaseStatus>> expected) {
		for (CaseStatus from : expected.keySet()) {
			assertThat(CaseWorkflow.next(type, from, dispatched)).as("%s from %s (dispatched=%s)", type, from, dispatched)
				.containsExactlyInAnyOrderElementsOf(expected.get(from));
			for (CaseStatus to : CaseStatus.values()) {
				boolean allowed = expected.get(from).contains(to);
				if (allowed) {
					assertThatCode(() -> CaseWorkflow.requireAllowed(type, from, to, dispatched))
						.as("%s: %s -> %s", type, from, to)
						.doesNotThrowAnyException();
				}
				else {
					assertThatThrownBy(() -> CaseWorkflow.requireAllowed(type, from, to, dispatched))
						.as("%s: %s -> %s", type, from, to)
						.isInstanceOfSatisfying(ConflictException.class,
								(ex) -> assertThat(ex.code()).isEqualTo("case.invalid-status-transition"));
				}
			}
		}
	}

	@Test
	void aServiceRequestFollowsItsStages() {
		assertMatches(SERVICE_REQUEST, false, SERVICE_REQUEST_MOVES);
	}

	@Test
	void aRepairDoneOnSiteFollowsItsStages() {
		assertMatches(EQUIPMENT_REPAIR, false, ON_SITE_REPAIR_MOVES);
	}

	@Test
	void aRepairOfDispatchedEquipmentFollowsItsStages() {
		assertMatches(EQUIPMENT_REPAIR, true, DISPATCHED_REPAIR_MOVES);
	}

	@Test
	void nothingCanHappenToAFinishedCase() {
		for (CaseType type : CaseType.values()) {
			for (CaseStatus finished : EnumSet.of(CLOSED, CANCELLED)) {
				assertThat(CaseWorkflow.next(type, finished, false)).isEmpty();
				assertThat(CaseWorkflow.next(type, finished, true)).isEmpty();
			}
		}
	}

	@Test
	void noStageLeadsToItselfOrBackToReported() {
		for (CaseType type : CaseType.values()) {
			for (CaseStatus from : CaseStatus.values()) {
				for (boolean dispatched : new boolean[] { false, true }) {
					assertThat(CaseWorkflow.next(type, from, dispatched)).as("%s from %s", type, from)
						.doesNotContain(from, REPORTED);
				}
			}
		}
	}

	/** The stages of one kind of case never appear in the other. */
	@Test
	void eachKindOfCaseKeepsToItsOwnStages() {
		Set<CaseStatus> repairOnly = EnumSet.of(LETTER_PREPARED, AWAITING_TRANSFER, DISPATCHED, RECEIVED,
				UNDER_INSPECTION, AWAITING_APPROVAL, REPAIRING, RETURNED);
		Set<CaseStatus> serviceOnly = EnumSet.of(IN_PROGRESS, WAITING, RESOLVED);

		for (CaseStatus from : CaseStatus.values()) {
			assertThat(CaseWorkflow.next(SERVICE_REQUEST, from, false)).doesNotContainAnyElementsOf(repairOnly);
			assertThat(CaseWorkflow.next(EQUIPMENT_REPAIR, from, false)).doesNotContainAnyElementsOf(serviceOnly);
			assertThat(CaseWorkflow.next(EQUIPMENT_REPAIR, from, true)).doesNotContainAnyElementsOf(serviceOnly);
		}
	}

	/** Blueprint rule: equipment cannot be received before it is dispatched. */
	@Test
	void equipmentCanOnlyBeReceivedStraightAfterBeingDispatched() {
		for (CaseStatus from : CaseStatus.values()) {
			for (boolean dispatched : new boolean[] { false, true }) {
				assertThat(CaseWorkflow.next(EQUIPMENT_REPAIR, from, dispatched).contains(RECEIVED))
					.as("RECEIVED from %s", from)
					.isEqualTo(from == DISPATCHED);
			}
		}
	}

	/** Equipment that was sent away has to come back before its case can be closed. */
	@Test
	void aCaseWithDispatchedEquipmentCanOnlyBeClosedOnceItIsReturned() {
		for (CaseStatus from : CaseStatus.values()) {
			assertThat(CaseWorkflow.next(EQUIPMENT_REPAIR, from, true).contains(CLOSED)).as("CLOSED from %s", from)
				.isEqualTo(from == RETURNED);
		}
	}

	@Test
	void equipmentThatNeverLeftCannotBeReturned() {
		for (CaseStatus from : CaseStatus.values()) {
			assertThat(CaseWorkflow.next(EQUIPMENT_REPAIR, from, false)).as("from %s", from).doesNotContain(RETURNED);
		}
	}

	/** Once equipment is on its way, the case has to be followed until it is back. */
	@Test
	void aRepairCannotBeCancelledOnceTheEquipmentHasBeenDispatched() {
		// Every stage a repair can be in from the moment the equipment leaves.
		for (CaseStatus from : DISPATCHED_REPAIR_MOVES.keySet()) {
			assertThat(CaseWorkflow.next(EQUIPMENT_REPAIR, from, true)).as("from %s", from).doesNotContain(CANCELLED);
		}
		// And a repair done on site cannot be cancelled once work on it has begun, either.
		for (CaseStatus from : EnumSet.of(UNDER_INSPECTION, AWAITING_APPROVAL, REPAIRING)) {
			assertThat(CaseWorkflow.next(EQUIPMENT_REPAIR, from, false)).as("from %s", from).doesNotContain(CANCELLED);
		}
	}

	// --- the case applying the rules --------------------------------------------------------

	private static ServiceCase serviceRequest() {
		return ServiceCase.report("IT-2026-0001", SERVICE_REQUEST, new CaseDetails(CaseCategory.SOFTWARE,
				CasePriority.NORMAL, "Install office suite", "Please.", null, null, null, null),
				UUID.randomUUID());
	}

	private static final Instant NOW = Instant.parse("2026-12-14T08:00:00Z");

	@Test
	void resolvingOrClosingNeedsAnAccountOfWhatWasDone() {
		ServiceCase serviceCase = serviceRequest();
		serviceCase.moveTo(IN_PROGRESS, false, null, NOW);

		assertThatThrownBy(() -> serviceCase.moveTo(RESOLVED, false, "  ", NOW)).isInstanceOfSatisfying(
				ConflictException.class, (ex) -> assertThat(ex.code()).isEqualTo("case.resolution-required"));
		assertThat(serviceCase.getStatus()).isEqualTo(IN_PROGRESS);

		serviceCase.moveTo(RESOLVED, false, " Installed version 7. ", NOW);
		assertThat(serviceCase.getResolution()).isEqualTo("Installed version 7.");
		assertThat(serviceCase.getClosedAt()).isNull();

		// The account given when resolving is enough to close.
		assertThat(serviceCase.moveTo(CLOSED, false, null, NOW)).isEqualTo(RESOLVED);
		assertThat(serviceCase.getClosedAt()).isEqualTo(NOW);
		assertThat(serviceCase.getResolution()).isEqualTo("Installed version 7.");
	}

	@Test
	void takingAResolvedCaseUpAgainDiscardsTheOldResolution() {
		ServiceCase serviceCase = serviceRequest();
		serviceCase.moveTo(IN_PROGRESS, false, null, NOW);
		serviceCase.moveTo(RESOLVED, false, "Restarted the service.", NOW);

		serviceCase.moveTo(IN_PROGRESS, false, null, NOW);

		assertThat(serviceCase.getResolution()).isNull();
		assertThatThrownBy(() -> serviceCase.moveTo(RESOLVED, false, null, NOW)).isInstanceOf(ConflictException.class);
	}

	@Test
	void aNoteGivenOnAnOrdinaryMoveIsNotMistakenForAResolution() {
		ServiceCase serviceCase = serviceRequest();

		serviceCase.moveTo(IN_PROGRESS, false, "Looking into it", NOW);

		assertThat(serviceCase.getResolution()).isNull();
	}

	@Test
	void aFinishedCaseCannotBeAssignedOrChanged() {
		ServiceCase serviceCase = serviceRequest();
		serviceCase.moveTo(CANCELLED, false, null, NOW);

		assertThatThrownBy(() -> serviceCase.assignTo(UUID.randomUUID()))
			.isInstanceOfSatisfying(ConflictException.class, (ex) -> assertThat(ex.code()).isEqualTo("case.finished"));
		assertThatThrownBy(() -> serviceCase.moveTo(IN_PROGRESS, false, null, NOW))
			.isInstanceOf(ConflictException.class);
	}

	// --- the next action ----------------------------------------------------------------------

	@Test
	void theNextActionIsTidiedAndReportsWhetherItChanged() {
		ServiceCase serviceCase = serviceRequest();

		assertThat(serviceCase.changeNextAction("  Collect the licence key from Finance  ")).isTrue();
		assertThat(serviceCase.getNextAction()).isEqualTo("Collect the licence key from Finance");
		assertThat(serviceCase.changeNextAction("Collect the licence key from Finance")).isFalse();

		assertThat(serviceCase.changeNextAction("   ")).isTrue();
		assertThat(serviceCase.getNextAction()).isNull();
		assertThat(serviceCase.changeNextAction(null)).isFalse();
	}

	@Test
	void theNextActionSurvivesOrdinaryMovesAndIsClearedWhenTheCaseFinishes() {
		for (CaseStatus ending : Set.of(CLOSED, CANCELLED)) {
			ServiceCase serviceCase = serviceRequest();
			serviceCase.changeNextAction("Ring the supplier");
			serviceCase.moveTo(IN_PROGRESS, false, null, NOW);
			serviceCase.moveTo(RESOLVED, false, "Installed.", NOW);
			assertThat(serviceCase.getNextAction()).isEqualTo("Ring the supplier");
			if (ending == CANCELLED) {
				serviceCase.moveTo(IN_PROGRESS, false, null, NOW);
			}

			serviceCase.moveTo(ending, false, "Installed.", NOW);

			assertThat(serviceCase.getNextAction()).as("after " + ending).isNull();
			assertThatThrownBy(() -> serviceCase.changeNextAction("One more thing")).isInstanceOfSatisfying(
					ConflictException.class, (ex) -> assertThat(ex.code()).isEqualTo("case.finished"));
		}
	}

}
