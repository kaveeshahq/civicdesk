package com.civicdesk.problem;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import com.civicdesk.shared.error.DomainException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What a problem must say, which stage can follow which and what has to be said to get there,
 * when a problem may claim to know its cause, and the life of a corrective action.
 */
class ProblemTest {

	private static final UUID RECORDER = UUID.randomUUID();

	private static final UUID SWITCH = UUID.randomUUID();

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);

	private static final Instant NOW = Instant.parse("2026-12-21T04:30:00Z");

	private static final Function<UUID, String> ASSET_NUMBERS = (assetId) -> "AST-0042";

	private static ProblemDetails details(String title, UUID assetId, String rootCause, String workaround,
			boolean knownIssue) {
		return new ProblemDetails(title, "The network at Polonnaruwa has gone down three times since October.",
				ProblemCategory.NETWORK, assetId, rootCause, workaround, knownIssue);
	}

	private static Problem recorded() {
		return Problem.record("PRB-2026-0001", details("Core switch keeps failing", null, null, null, false),
				RECORDER);
	}

	private static Problem at(ProblemStatus status) {
		Problem problem = recorded();
		if (status == ProblemStatus.INVESTIGATING) {
			problem.moveTo(ProblemStatus.INVESTIGATING, null, null, null, 0);
		}
		if (status.knowsCause()) {
			problem.moveTo(ProblemStatus.IDENTIFIED, null, "The power supply overheats.", null, 0);
		}
		if (status == ProblemStatus.RESOLVED || status == ProblemStatus.CLOSED) {
			problem.moveTo(ProblemStatus.RESOLVED, null, null, "A new power supply and a fan were fitted.", 0);
		}
		if (status == ProblemStatus.CLOSED) {
			problem.moveTo(ProblemStatus.CLOSED, null, null, null, 0);
		}
		if (status == ProblemStatus.WITHDRAWN) {
			problem.withdraw("Entered twice");
		}
		return problem;
	}

	private static void refused(ThrowingCallable attempt, String code) {
		assertThatThrownBy(attempt).isInstanceOfSatisfying(DomainException.class,
				(ex) -> assertThat(ex.code()).isEqualTo(code));
	}

	// --- writing one down --------------------------------------------------------------------

	@Test
	void aNewProblemIsOpenBelongsToWhoeverWroteItDownAndDoesNotKnowItsCause() {
		Problem problem = Problem.record("PRB-2026-0001",
				details("  Core switch keeps failing  ", SWITCH, null, "  Restart the switch.  ", true), RECORDER);

		assertThat(problem.getProblemNumber()).isEqualTo("PRB-2026-0001");
		assertThat(problem.getStatus()).isEqualTo(ProblemStatus.OPEN);
		assertThat(problem.getTitle()).isEqualTo("Core switch keeps failing");
		assertThat(problem.getWorkaround()).isEqualTo("Restart the switch.");
		assertThat(problem.isKnownIssue()).isTrue();
		assertThat(problem.getAssetId()).isEqualTo(SWITCH);
		assertThat(problem.getAssignedTo()).isEqualTo(RECORDER);
		assertThat(problem.getRecordedBy()).isEqualTo(RECORDER);
		assertThat(problem.getRootCause()).isNull();
		assertThat(problem.getResolution()).isNull();
		assertThat(problem.described()).isEqualTo("PRB-2026-0001: Core switch keeps failing");
	}

	@Test
	void aProblemNeedsATitleADescriptionAndACategory() {
		assertThatThrownBy(() -> Problem.record("PRB-2026-0001", details(" ", null, null, null, false), RECORDER))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Problem.record("PRB-2026-0001",
				new ProblemDetails("x", "x", null, null, null, null, false), RECORDER))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Problem.record(null, details("x", null, null, null, false), RECORDER))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void aKnownIssueSaysWhatToDoMeanwhile() {
		refused(() -> Problem.record("PRB-2026-0001", details("x", null, null, "  ", true), RECORDER),
				"problem.workaround-required");
		Problem problem = at(ProblemStatus.OPEN);
		refused(() -> problem.changeDetails(details("Core switch keeps failing", null, null, null, true), ASSET_NUMBERS),
				"problem.workaround-required");
		assertThat(problem.isKnownIssue()).isFalse();
	}

	@Test
	void aNewProblemCannotAlreadyClaimToKnowItsCause() {
		refused(() -> Problem.record("PRB-2026-0001", details("x", null, "Bad luck", null, false), RECORDER),
				"problem.root-cause-too-early");
	}

	// --- stages ------------------------------------------------------------------------------

	@Test
	void eachStageAllowsOnlyTheMovesThatMakeSense() {
		assertThat(ProblemStatus.OPEN.next()).containsExactlyInAnyOrder(ProblemStatus.INVESTIGATING,
				ProblemStatus.IDENTIFIED);
		assertThat(ProblemStatus.INVESTIGATING.next()).containsExactly(ProblemStatus.IDENTIFIED);
		assertThat(ProblemStatus.IDENTIFIED.next()).containsExactlyInAnyOrder(ProblemStatus.INVESTIGATING,
				ProblemStatus.RESOLVED);
		assertThat(ProblemStatus.RESOLVED.next()).containsExactlyInAnyOrder(ProblemStatus.IDENTIFIED,
				ProblemStatus.CLOSED);
		assertThat(ProblemStatus.CLOSED.next()).isEmpty();
		assertThat(ProblemStatus.WITHDRAWN.next()).isEmpty();
		for (ProblemStatus status : ProblemStatus.values()) {
			assertThat(status.next()).as("%s", status).doesNotContain(status, ProblemStatus.OPEN, ProblemStatus.WITHDRAWN);
		}
		refused(() -> recorded().moveTo(ProblemStatus.RESOLVED, null, "x", "x", 0),
				"problem.invalid-status-transition");
		refused(() -> at(ProblemStatus.INVESTIGATING).moveTo(ProblemStatus.CLOSED, null, null, null, 0),
				"problem.invalid-status-transition");
	}

	@Test
	void identifyingTheCauseSaysWhatItIs() {
		Problem problem = at(ProblemStatus.INVESTIGATING);

		refused(() -> problem.moveTo(ProblemStatus.IDENTIFIED, "Found it", "  ", null, 0), "problem.root-cause-required");
		assertThat(problem.getStatus()).isEqualTo(ProblemStatus.INVESTIGATING);

		assertThat(problem.moveTo(ProblemStatus.IDENTIFIED, null, "  The power supply overheats.  ", null, 0))
			.isEqualTo(ProblemStatus.INVESTIGATING);
		assertThat(problem.getStatus()).isEqualTo(ProblemStatus.IDENTIFIED);
		assertThat(problem.getRootCause()).isEqualTo("The power supply overheats.");
	}

	@Test
	void aCauseThatTurnsOutWrongIsTakenBackWithTheReason() {
		Problem problem = at(ProblemStatus.IDENTIFIED);

		refused(() -> problem.moveTo(ProblemStatus.INVESTIGATING, null, null, null, 0), "problem.note-required");
		problem.moveTo(ProblemStatus.INVESTIGATING, "It failed again with a new power supply.", null, null, 0);

		assertThat(problem.getStatus()).isEqualTo(ProblemStatus.INVESTIGATING);
		assertThat(problem.getRootCause()).isNull();
	}

	@Test
	void resolvingSaysWhatWasDoneAndWaitsForEveryAction() {
		Problem problem = at(ProblemStatus.IDENTIFIED);

		refused(() -> problem.moveTo(ProblemStatus.RESOLVED, "Done", null, null, 0), "problem.resolution-required");
		refused(() -> problem.moveTo(ProblemStatus.RESOLVED, null, null, "Fitted a fan.", 2), "problem.actions-open");
		assertThat(problem.getStatus()).isEqualTo(ProblemStatus.IDENTIFIED);

		problem.moveTo(ProblemStatus.RESOLVED, null, null, "  Fitted a fan.  ", 0);
		assertThat(problem.getStatus()).isEqualTo(ProblemStatus.RESOLVED);
		assertThat(problem.getResolution()).isEqualTo("Fitted a fan.");
		assertThat(problem.getRootCause()).isEqualTo("The power supply overheats.");
		refused(problem::requireBeingWorkedOn, "problem.resolved");
	}

	@Test
	void troubleThatComesBackReopensTheProblemAndKeepsTheCauseUnlessANewOneIsGiven() {
		Problem problem = at(ProblemStatus.RESOLVED);

		refused(() -> problem.moveTo(ProblemStatus.IDENTIFIED, " ", null, null, 0), "problem.note-required");
		problem.moveTo(ProblemStatus.IDENTIFIED, "It overheated again in March.", null, null, 0);
		assertThat(problem.getStatus()).isEqualTo(ProblemStatus.IDENTIFIED);
		assertThat(problem.getResolution()).isNull();
		assertThat(problem.getRootCause()).isEqualTo("The power supply overheats.");

		problem.moveTo(ProblemStatus.RESOLVED, null, null, "Moved to a cooler room.", 0);
		problem.moveTo(ProblemStatus.IDENTIFIED, "Still failing.", "The room has no ventilation.", null, 0);
		assertThat(problem.getRootCause()).isEqualTo("The room has no ventilation.");
	}

	@Test
	void closedAndWithdrawnAreFinal() {
		Problem closed = at(ProblemStatus.CLOSED);
		refused(() -> closed.moveTo(ProblemStatus.IDENTIFIED, "Again", null, null, 0), "problem.closed");
		refused(() -> closed.withdraw("A mistake"), "problem.closed");
		refused(() -> closed.assignTo(UUID.randomUUID()), "problem.closed");
		refused(() -> closed.changeDetails(details("x", null, "x", null, false), ASSET_NUMBERS), "problem.closed");
		refused(closed::requireBeingWorkedOn, "problem.closed");

		Problem withdrawn = at(ProblemStatus.OPEN);
		withdrawn.changeDetails(details("Core switch keeps failing", null, null, "Restart it.", true), ASSET_NUMBERS);
		withdrawn.withdraw("  Entered twice  ");
		assertThat(withdrawn.getStatus()).isEqualTo(ProblemStatus.WITHDRAWN);
		assertThat(withdrawn.getWithdrawnReason()).isEqualTo("Entered twice");
		// One entered by mistake is nothing for people to recognise.
		assertThat(withdrawn.isKnownIssue()).isFalse();
		refused(() -> withdrawn.withdraw("Again"), "problem.withdrawn");
		refused(() -> withdrawn.moveTo(ProblemStatus.INVESTIGATING, null, null, null, 0), "problem.withdrawn");
		assertThatThrownBy(() -> at(ProblemStatus.OPEN).withdraw(" ")).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void aProblemThatWasClosedCannotBeClosedWithOpenActions() {
		refused(() -> at(ProblemStatus.RESOLVED).moveTo(ProblemStatus.CLOSED, null, null, null, 1),
				"problem.actions-open");
	}

	// --- who is responsible ------------------------------------------------------------------

	@Test
	void someoneIsAlwaysResponsible() {
		Problem problem = recorded();
		UUID colleague = UUID.randomUUID();

		assertThat(problem.assignTo(RECORDER)).isFalse();
		assertThat(problem.assignTo(colleague)).isTrue();
		assertThat(problem.getAssignedTo()).isEqualTo(colleague);
		assertThat(problem.getRecordedBy()).isEqualTo(RECORDER);
		assertThatThrownBy(() -> problem.assignTo(null)).isInstanceOf(IllegalArgumentException.class);
	}

	// --- corrections -------------------------------------------------------------------------

	@Test
	void aCorrectionReportsEachThingThatChanged() {
		Problem problem = at(ProblemStatus.IDENTIFIED);

		List<String> changes = problem.changeDetails(new ProblemDetails("Core switch at Polonnaruwa keeps failing",
				"It has gone down four times.", ProblemCategory.HARDWARE, SWITCH, "The power supply overheats in the afternoon.",
				"Restart the switch.", true), ASSET_NUMBERS);

		assertThat(changes).containsExactly(
				"Title: Core switch keeps failing → Core switch at Polonnaruwa keeps failing", "Description changed",
				"Category: Network → Hardware", "Asset: (none) → AST-0042", "Root cause reworded", "Workaround added",
				"Known issue: no → yes");
		assertThat(problem.getStatus()).isEqualTo(ProblemStatus.IDENTIFIED);
		assertThat(problem.changeDetails(new ProblemDetails("Core switch at Polonnaruwa keeps failing",
				"It has gone down four times.", ProblemCategory.HARDWARE, SWITCH, "The power supply overheats in the afternoon.",
				"Restart the switch.", true), ASSET_NUMBERS))
			.isEmpty();
		assertThat(problem.changeDetails(new ProblemDetails("Core switch at Polonnaruwa keeps failing",
				"It has gone down four times.", ProblemCategory.HARDWARE, null, "The power supply overheats in the afternoon.",
				null, false), ASSET_NUMBERS))
			.containsExactly("Asset: AST-0042 → (none)", "Workaround removed", "Known issue: yes → no");
	}

	@Test
	void theRootCauseCanBeRewordedOnlyWhileTheProblemKnowsIt() {
		refused(() -> at(ProblemStatus.INVESTIGATING)
			.changeDetails(details("Core switch keeps failing", null, "A guess", null, false), ASSET_NUMBERS),
				"problem.root-cause-too-early");
		refused(() -> at(ProblemStatus.IDENTIFIED)
			.changeDetails(details("Core switch keeps failing", null, " ", null, false), ASSET_NUMBERS),
				"problem.root-cause-required");
		refused(() -> at(ProblemStatus.RESOLVED)
			.changeDetails(details("Core switch keeps failing", null, null, null, false), ASSET_NUMBERS),
				"problem.root-cause-required");
	}

	// --- corrective actions ------------------------------------------------------------------

	private static ProblemAction action() {
		return ProblemAction.ask(UUID.randomUUID(), "  Fit a fan in the rack.  ", RECORDER, TODAY.plusDays(14), RECORDER,
				TODAY);
	}

	@Test
	void anActionSaysWhatByWhomAndByWhen() {
		ProblemAction action = action();

		assertThat(action.getDescription()).isEqualTo("Fit a fan in the rack.");
		assertThat(action.getStatus()).isEqualTo(ProblemActionStatus.OPEN);
		assertThat(action.getAssignedTo()).isEqualTo(RECORDER);
		assertThat(action.getDueOn()).isEqualTo(TODAY.plusDays(14));
		assertThat(action.isOpen()).isTrue();
		assertThat(action.getClosedAt()).isNull();
		// Due today is not yet late; the day after it is.
		assertThat(action.isOverdue(TODAY.plusDays(14))).isFalse();
		assertThat(action.isOverdue(TODAY.plusDays(15))).isTrue();

		UUID problem = UUID.randomUUID();
		assertThatThrownBy(() -> ProblemAction.ask(problem, " ", RECORDER, TODAY, RECORDER, TODAY))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ProblemAction.ask(problem, "x", null, TODAY, RECORDER, TODAY))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ProblemAction.ask(problem, "x", RECORDER, null, RECORDER, TODAY))
			.isInstanceOf(IllegalArgumentException.class);
		refused(() -> ProblemAction.ask(problem, "x", RECORDER, TODAY.minusDays(1), RECORDER, TODAY),
				"problem.action-due-in-past");
		assertThat(ProblemAction.ask(problem, "x", RECORDER, TODAY, RECORDER, TODAY).getDueOn()).isEqualTo(TODAY);
	}

	@Test
	void anActionThatIsAlreadyLateCanStillBeRewordedOrGivenToSomeoneElse() {
		ProblemAction action = action();
		UUID colleague = UUID.randomUUID();
		LocalDate later = TODAY.plusDays(30);

		action.change("Fit two fans in the rack.", colleague, TODAY.plusDays(14), later);
		assertThat(action.getDescription()).isEqualTo("Fit two fans in the rack.");
		assertThat(action.getAssignedTo()).isEqualTo(colleague);
		assertThat(action.getDueOn()).isEqualTo(TODAY.plusDays(14));
		// A new day, though, cannot already have passed.
		refused(() -> action.change("Fit two fans in the rack.", colleague, TODAY.plusDays(20), later),
				"problem.action-due-in-past");
		action.change("Fit two fans in the rack.", colleague, later.plusDays(7), later);
		assertThat(action.getDueOn()).isEqualTo(later.plusDays(7));
		assertThat(action.isOverdue(later)).isFalse();
	}

	@Test
	void anActionEndsByBeingDoneOrByBeingDroppedWithAReason() {
		ProblemAction done = action();
		done.complete("  Fitted on Monday.  ", RECORDER, NOW);
		assertThat(done.getStatus()).isEqualTo(ProblemActionStatus.DONE);
		assertThat(done.getClosedNote()).isEqualTo("Fitted on Monday.");
		assertThat(done.getClosedBy()).isEqualTo(RECORDER);
		assertThat(done.getClosedAt()).isEqualTo(NOW);
		assertThat(done.isOverdue(TODAY.plusYears(1))).isFalse();
		refused(() -> done.complete(null, RECORDER, NOW), "problem.action-closed");
		refused(() -> done.drop("Changed our minds", RECORDER, NOW), "problem.action-closed");
		refused(() -> done.change("x", RECORDER, TODAY.plusDays(14), TODAY), "problem.action-closed");

		ProblemAction silent = action();
		silent.complete(" ", RECORDER, NOW);
		assertThat(silent.getClosedNote()).isNull();

		ProblemAction dropped = action();
		assertThatThrownBy(() -> dropped.drop(" ", RECORDER, NOW)).isInstanceOf(IllegalArgumentException.class);
		dropped.drop("The rack is being replaced anyway.", RECORDER, NOW);
		assertThat(dropped.getStatus()).isEqualTo(ProblemActionStatus.DROPPED);
		assertThat(dropped.getClosedNote()).isEqualTo("The rack is being replaced anyway.");
		refused(() -> dropped.complete(null, RECORDER, NOW), "problem.action-closed");
	}

}
