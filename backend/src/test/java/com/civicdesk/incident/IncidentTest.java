package com.civicdesk.incident;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import com.civicdesk.shared.error.DomainException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What an incident must say, which stage can follow which and what has to be said to get
 * there, when things are taken to work again, and what a correction reports.
 */
class IncidentTest {

	private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");

	/** 10:00 in Colombo on 20 December 2026. */
	private static final Instant NOW = Instant.parse("2026-12-20T04:30:00Z");

	private static final Instant BEGAN = NOW.minus(Duration.ofHours(2));

	private static final UUID RECORDER = UUID.randomUUID();

	private static final UUID SERVER = UUID.randomUUID();

	private static final Function<UUID, String> ASSET_NUMBERS = (assetId) -> "AST-0042";

	private static IncidentDetails details(String title, IncidentSeverity severity, boolean major, Instant startedAt,
			UUID assetId) {
		return new IncidentDetails(title, "Nobody at the centre can reach the file server or the internet.",
				IncidentCategory.NETWORK, severity, major, startedAt, Set.of(), assetId);
	}

	private static IncidentDetails networkDown() {
		return details("Network down at Polonnaruwa", IncidentSeverity.HIGH, false, BEGAN, null);
	}

	private static Incident recorded() {
		return Incident.record("INC-2026-0001", networkDown(), RECORDER, NOW);
	}

	private static Incident at(IncidentStatus status) {
		Incident incident = recorded();
		switch (status) {
			case INVESTIGATING -> incident.moveTo(IncidentStatus.INVESTIGATING, null, null, null, NOW);
			case MITIGATED -> incident.moveTo(IncidentStatus.MITIGATED, "Switched to the 4G router.", null, null, NOW);
			case RESOLVED -> incident.moveTo(IncidentStatus.RESOLVED, null, "Replaced the switch.", null, NOW);
			case CLOSED -> {
				incident.moveTo(IncidentStatus.RESOLVED, null, "Replaced the switch.", null, NOW);
				incident.moveTo(IncidentStatus.CLOSED, null, null, null, NOW);
			}
			case WITHDRAWN -> incident.withdraw("Entered twice");
			default -> {
			}
		}
		return incident;
	}

	private static void assertRefused(ThrowingCallable attempt, String code) {
		assertThatThrownBy(attempt).isInstanceOfSatisfying(DomainException.class,
				(ex) -> assertThat(ex.code()).isEqualTo(code));
	}

	// --- writing one down --------------------------------------------------------------------

	@Test
	void aNewIncidentIsOpenAndBelongsToWhoeverWroteItDown() {
		Incident incident = Incident.record("INC-2026-0001",
				details("  Network down at Polonnaruwa  ", IncidentSeverity.HIGH, true, BEGAN, SERVER), RECORDER, NOW);

		assertThat(incident.getStatus()).isEqualTo(IncidentStatus.OPEN);
		assertThat(incident.getTitle()).isEqualTo("Network down at Polonnaruwa");
		assertThat(incident.isMajor()).isTrue();
		assertThat(incident.getStartedAt()).isEqualTo(BEGAN);
		assertThat(incident.getAssetId()).isEqualTo(SERVER);
		assertThat(incident.getAssignedTo()).isEqualTo(RECORDER);
		assertThat(incident.getRecordedBy()).isEqualTo(RECORDER);
		assertThat(incident.getRestoredAt()).isNull();
		assertThat(incident.downtime()).isNull();
		assertThat(incident.described()).isEqualTo("INC-2026-0001: Network down at Polonnaruwa");
	}

	@Test
	void aDisruptionBeginsNowUnlessItIsSaidWhen() {
		Incident incident = Incident.record("INC-2026-0001",
				details("Email not working", IncidentSeverity.MEDIUM, false, null, null), RECORDER, NOW);

		assertThat(incident.getStartedAt()).isEqualTo(NOW);
	}

	@Test
	void aDisruptionCannotBeginInTheFuture() {
		assertRefused(() -> Incident.record("INC-2026-0001",
				details("Planned for later", IncidentSeverity.LOW, false, NOW.plusSeconds(60), null), RECORDER, NOW),
				"incident.time-in-future");
	}

	@Test
	void anIncidentNeedsATitleAndADescription() {
		assertThatThrownBy(() -> Incident.record("INC-2026-0001",
				details("   ", IncidentSeverity.LOW, false, BEGAN, null), RECORDER, NOW))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Incident.record("INC-2026-0001", new IncidentDetails("Title", " ",
				IncidentCategory.OTHER, IncidentSeverity.LOW, false, BEGAN, Set.of(), null), RECORDER, NOW))
			.isInstanceOf(IllegalArgumentException.class);
	}

	// --- stages ------------------------------------------------------------------------------

	@Test
	void eachStageLeadsOnlyWhereItMakesSense() {
		assertThat(IncidentStatus.OPEN.next()).containsExactlyInAnyOrder(IncidentStatus.INVESTIGATING,
				IncidentStatus.MITIGATED, IncidentStatus.RESOLVED);
		assertThat(IncidentStatus.INVESTIGATING.next()).containsExactlyInAnyOrder(IncidentStatus.MITIGATED,
				IncidentStatus.RESOLVED);
		assertThat(IncidentStatus.MITIGATED.next()).containsExactlyInAnyOrder(IncidentStatus.INVESTIGATING,
				IncidentStatus.RESOLVED);
		assertThat(IncidentStatus.RESOLVED.next()).containsExactlyInAnyOrder(IncidentStatus.INVESTIGATING,
				IncidentStatus.CLOSED);
		assertThat(IncidentStatus.CLOSED.next()).isEmpty();
		assertThat(IncidentStatus.WITHDRAWN.next()).isEmpty();
		// Withdrawing is never a step in handling an incident.
		for (IncidentStatus status : IncidentStatus.values()) {
			assertThat(status.next()).as("%s", status).doesNotContain(IncidentStatus.WITHDRAWN, IncidentStatus.OPEN);
		}
	}

	@Test
	void aMoveThatMakesNoSenseIsRefusedAndChangesNothing() {
		Incident open = recorded();
		assertRefused(() -> open.moveTo(IncidentStatus.CLOSED, null, null, null, NOW),
				"incident.invalid-status-transition");
		assertRefused(() -> open.moveTo(IncidentStatus.OPEN, null, null, null, NOW),
				"incident.invalid-status-transition");
		assertRefused(() -> open.moveTo(IncidentStatus.WITHDRAWN, "A mistake", null, null, NOW),
				"incident.invalid-status-transition");
		assertThat(open.getStatus()).isEqualTo(IncidentStatus.OPEN);

		Incident investigating = at(IncidentStatus.INVESTIGATING);
		assertRefused(() -> investigating.moveTo(IncidentStatus.CLOSED, null, null, null, NOW),
				"incident.invalid-status-transition");
	}

	@Test
	void startingOnAnIncidentNeedsNothingSaid() {
		Incident incident = recorded();

		IncidentStatus from = incident.moveTo(IncidentStatus.INVESTIGATING, null, null, null, NOW);

		assertThat(from).isEqualTo(IncidentStatus.OPEN);
		assertThat(incident.getStatus()).isEqualTo(IncidentStatus.INVESTIGATING);
		assertThat(incident.getRestoredAt()).isNull();
	}

	@Test
	void mitigatingSaysWhatTheWorkaroundIsAndThatThingsWorkAgain() {
		Incident incident = at(IncidentStatus.INVESTIGATING);

		assertRefused(() -> incident.moveTo(IncidentStatus.MITIGATED, "  ", null, null, NOW), "incident.note-required");
		assertThat(incident.getStatus()).isEqualTo(IncidentStatus.INVESTIGATING);

		incident.moveTo(IncidentStatus.MITIGATED, "Switched to the 4G router.", null, null, NOW);
		assertThat(incident.getStatus()).isEqualTo(IncidentStatus.MITIGATED);
		assertThat(incident.getRestoredAt()).isEqualTo(NOW);
		assertThat(incident.getResolution()).isNull();
		assertThat(incident.downtime()).isEqualTo(Duration.ofHours(2));
	}

	@Test
	void resolvingSaysWhatPutItRight() {
		Incident incident = at(IncidentStatus.INVESTIGATING);

		assertRefused(() -> incident.moveTo(IncidentStatus.RESOLVED, "Done", " ", null, NOW),
				"incident.resolution-required");

		incident.moveTo(IncidentStatus.RESOLVED, null, "  Replaced the switch.  ", NOW.minusSeconds(600), NOW);
		assertThat(incident.getStatus()).isEqualTo(IncidentStatus.RESOLVED);
		assertThat(incident.getResolution()).isEqualTo("Replaced the switch.");
		assertThat(incident.getRestoredAt()).isEqualTo(NOW.minusSeconds(600));
		assertThat(incident.downtime()).isEqualTo(Duration.ofMinutes(110));
	}

	@Test
	void whatAlreadyWorkedByAWorkaroundDidNotStartWorkingWhenItWasResolved() {
		Incident incident = recorded();
		incident.moveTo(IncidentStatus.MITIGATED, "Switched to the 4G router.", null, NOW.minusSeconds(3600), NOW);

		incident.moveTo(IncidentStatus.RESOLVED, null, "Replaced the switch.", null, NOW);

		assertThat(incident.getRestoredAt()).isEqualTo(NOW.minusSeconds(3600));
		// Unless it is said otherwise.
		Incident corrected = at(IncidentStatus.MITIGATED);
		corrected.moveTo(IncidentStatus.RESOLVED, null, "Replaced the switch.", NOW.minusSeconds(60), NOW);
		assertThat(corrected.getRestoredAt()).isEqualTo(NOW.minusSeconds(60));
	}

	@Test
	void thingsCannotWorkAgainBeforeTheyStoppedOrInTheFuture() {
		Incident incident = at(IncidentStatus.INVESTIGATING);

		assertRefused(() -> incident.moveTo(IncidentStatus.MITIGATED, "Workaround", null, BEGAN.minusSeconds(1), NOW),
				"incident.restored-before-started");
		assertRefused(() -> incident.moveTo(IncidentStatus.RESOLVED, null, "Fixed", NOW.plusSeconds(1), NOW),
				"incident.time-in-future");
		assertThat(incident.getStatus()).isEqualTo(IncidentStatus.INVESTIGATING);
		assertThat(incident.getRestoredAt()).isNull();
		// The very moment it began is the earliest it can have been over.
		incident.moveTo(IncidentStatus.RESOLVED, null, "It was never really down.", BEGAN, NOW);
		assertThat(incident.downtime()).isEqualTo(Duration.ZERO);
	}

	@Test
	void lookingIntoItAgainSaysWhyAndTakesBackThatThingsWork() {
		for (IncidentStatus restored : List.of(IncidentStatus.MITIGATED, IncidentStatus.RESOLVED)) {
			Incident incident = at(restored);

			assertRefused(() -> incident.moveTo(IncidentStatus.INVESTIGATING, null, null, null, NOW),
					"incident.note-required");
			assertThat(incident.getStatus()).isEqualTo(restored);

			incident.moveTo(IncidentStatus.INVESTIGATING, "It is down again.", null, null, NOW);
			assertThat(incident.getStatus()).isEqualTo(IncidentStatus.INVESTIGATING);
			assertThat(incident.getRestoredAt()).as("%s", restored).isNull();
			assertThat(incident.getResolution()).isNull();
			assertThat(incident.downtime()).isNull();
		}
	}

	@Test
	void aClosedIncidentKeepsWhatItSaysAndIsFinal() {
		Incident incident = at(IncidentStatus.CLOSED);

		assertThat(incident.getResolution()).isEqualTo("Replaced the switch.");
		assertThat(incident.getRestoredAt()).isEqualTo(NOW);
		assertRefused(() -> incident.moveTo(IncidentStatus.INVESTIGATING, "Again", null, null, NOW), "incident.closed");
		assertRefused(() -> incident.changeDetails(networkDown(), ASSET_NUMBERS, COLOMBO, NOW), "incident.closed");
		assertRefused(() -> incident.assignTo(UUID.randomUUID()), "incident.closed");
		assertRefused(() -> incident.withdraw("A mistake after all"), "incident.closed");
		assertRefused(incident::requireOpen, "incident.closed");
	}

	// --- mistakes ----------------------------------------------------------------------------

	@Test
	void anIncidentEnteredByMistakeIsWithdrawnAtAnyStageBeforeItIsClosed() {
		for (IncidentStatus status : List.of(IncidentStatus.OPEN, IncidentStatus.INVESTIGATING,
				IncidentStatus.MITIGATED, IncidentStatus.RESOLVED)) {
			Incident incident = at(status);

			incident.withdraw("  Entered twice  ");

			assertThat(incident.getStatus()).as("%s", status).isEqualTo(IncidentStatus.WITHDRAWN);
			assertThat(incident.getWithdrawnReason()).isEqualTo("Entered twice");
			assertRefused(() -> incident.withdraw("Again"), "incident.withdrawn");
			assertRefused(() -> incident.moveTo(IncidentStatus.INVESTIGATING, "Again", null, null, NOW),
					"incident.withdrawn");
			assertRefused(() -> incident.changeDetails(networkDown(), ASSET_NUMBERS, COLOMBO, NOW),
					"incident.withdrawn");
		}
		assertThatThrownBy(() -> recorded().withdraw(" ")).isInstanceOf(IllegalArgumentException.class);
	}

	// --- who is responsible ------------------------------------------------------------------

	@Test
	void givingAnIncidentToWhoeverHasItChangesNothing() {
		Incident incident = recorded();
		UUID other = UUID.randomUUID();

		assertThat(incident.assignTo(RECORDER)).isFalse();
		assertThat(incident.assignTo(other)).isTrue();
		assertThat(incident.getAssignedTo()).isEqualTo(other);
		assertThat(incident.getRecordedBy()).isEqualTo(RECORDER);
		assertThatThrownBy(() -> incident.assignTo(null)).isInstanceOf(IllegalArgumentException.class);
	}

	// --- corrections -------------------------------------------------------------------------

	@Test
	void aCorrectionReportsEachChangedDetail() {
		Incident incident = recorded();

		List<String> changes = incident.changeDetails(new IncidentDetails("Network and phones down at Polonnaruwa",
				"The switch in the server room has failed.", IncidentCategory.SERVER, IncidentSeverity.CRITICAL, true,
				BEGAN.minus(Duration.ofMinutes(45)), Set.of(), SERVER), ASSET_NUMBERS, COLOMBO, NOW);

		assertThat(changes).containsExactly(
				"Title: Network down at Polonnaruwa → Network and phones down at Polonnaruwa", "Description changed",
				"Category: Network → Server", "Severity: High → Critical", "Major incident: no → yes",
				"Began: 2026-12-20 08:00 → 2026-12-20 07:15", "Asset: (none) → AST-0042");
		assertThat(incident.getSeverity()).isEqualTo(IncidentSeverity.CRITICAL);
		assertThat(incident.getAssetId()).isEqualTo(SERVER);
		assertThat(incident.getStatus()).isEqualTo(IncidentStatus.OPEN);
	}

	@Test
	void sayingTheSameAgainChangesNothing() {
		Incident incident = recorded();

		assertThat(incident.changeDetails(networkDown(), ASSET_NUMBERS, COLOMBO, NOW)).isEmpty();
		// A change too small to show in minutes is still told.
		assertThat(incident.changeDetails(
				details("Network down at Polonnaruwa", IncidentSeverity.HIGH, false, BEGAN.plusSeconds(5), null),
				ASSET_NUMBERS, COLOMBO, NOW))
			.containsExactly("Began: corrected by less than a minute");
	}

	@Test
	void theBeginningCannotBeMovedPastTheEndOrIntoTheFuture() {
		Incident incident = recorded();
		incident.moveTo(IncidentStatus.MITIGATED, "Workaround", null, NOW.minusSeconds(1800), NOW);

		assertRefused(() -> incident.changeDetails(
				details("Network down at Polonnaruwa", IncidentSeverity.HIGH, false, NOW.minusSeconds(60), null),
				ASSET_NUMBERS, COLOMBO, NOW), "incident.restored-before-started");
		assertRefused(() -> recorded().changeDetails(
				details("Network down at Polonnaruwa", IncidentSeverity.HIGH, false, NOW.plusSeconds(60), null),
				ASSET_NUMBERS, COLOMBO, NOW), "incident.time-in-future");
		assertThat(incident.getStartedAt()).isEqualTo(BEGAN);
	}

}
