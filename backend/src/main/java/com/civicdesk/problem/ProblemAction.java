package com.civicdesk.problem;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * One thing that is to be done about a problem: what, by whom and by when.
 *
 * <p>An action ends in one of two ways: it is done, or it is dropped with a reason. After
 * that it is a record of what was decided and cannot be changed.
 */
@Entity
@Table(name = "problem_action")
class ProblemAction extends InstitutionScopedEntity {

	@Column(name = "problem_id", updatable = false, nullable = false)
	private UUID problemId;

	@Column(name = "description", nullable = false, length = 1000)
	private String description;

	@Column(name = "assigned_to", nullable = false)
	private UUID assignedTo;

	@Column(name = "due_on", nullable = false)
	private LocalDate dueOn;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private ProblemActionStatus status;

	@Column(name = "added_by", updatable = false, nullable = false)
	private UUID addedBy;

	@Column(name = "closed_at")
	private Instant closedAt;

	@Column(name = "closed_by")
	private UUID closedBy;

	@Column(name = "closed_note", length = 1000)
	private String closedNote;

	protected ProblemAction() {
	}

	/**
	 * Asks for something to be done about a problem.
	 * @param assignedTo the membership of whoever is to do it
	 * @param addedBy the membership of whoever asks for it
	 * @param today the present day; a new action cannot already be due
	 */
	static ProblemAction ask(UUID problemId, String description, UUID assignedTo, LocalDate dueOn, UUID addedBy,
			LocalDate today) {
		if (problemId == null || addedBy == null) {
			throw new IllegalArgumentException("An action belongs to a problem and is asked for by someone.");
		}
		ProblemAction action = new ProblemAction();
		action.problemId = problemId;
		action.status = ProblemActionStatus.OPEN;
		action.addedBy = addedBy;
		action.say(description, assignedTo);
		action.dueOn = notPast(dueOn, today);
		return action;
	}

	/**
	 * Changes what is asked for, who is to do it or by when. A day that stays as it was is not
	 * checked again: an action that is already late can still be reworded or given to someone
	 * else.
	 */
	void change(String description, UUID assignedTo, LocalDate dueOn, LocalDate today) {
		requireOpen();
		say(description, assignedTo);
		if (dueOn == null) {
			throw new IllegalArgumentException("An action says by when it is to be done.");
		}
		if (!dueOn.equals(this.dueOn)) {
			this.dueOn = notPast(dueOn, today);
		}
	}

	private void say(String description, UUID assignedTo) {
		String what = Problem.tidy(description);
		if (what == null || assignedTo == null) {
			throw new IllegalArgumentException("An action says what is to be done and by whom.");
		}
		this.description = what;
		this.assignedTo = assignedTo;
	}

	private static LocalDate notPast(LocalDate dueOn, LocalDate today) {
		if (dueOn == null) {
			throw new IllegalArgumentException("An action says by when it is to be done.");
		}
		if (dueOn.isBefore(today)) {
			throw new InvalidRequestException("problem.action-due-in-past",
					"An action cannot be due on a day that has already passed.");
		}
		return dueOn;
	}

	/**
	 * Says the action was done.
	 * @param note what came of it, if there is anything to say
	 * @param by the membership of whoever says so
	 */
	void complete(String note, UUID by, Instant now) {
		end(ProblemActionStatus.DONE, Problem.tidy(note), by, now);
	}

	/**
	 * Gives the action up.
	 * @param reason why it will not be done
	 */
	void drop(String reason, UUID by, Instant now) {
		String why = Problem.tidy(reason);
		if (why == null) {
			throw new IllegalArgumentException("Dropping an action needs a reason.");
		}
		end(ProblemActionStatus.DROPPED, why, by, now);
	}

	private void end(ProblemActionStatus as, String note, UUID by, Instant now) {
		requireOpen();
		if (by == null || now == null) {
			throw new IllegalArgumentException("Ending an action says who did so and when.");
		}
		this.status = as;
		this.closedNote = note;
		this.closedBy = by;
		this.closedAt = now;
	}

	private void requireOpen() {
		if (this.status != ProblemActionStatus.OPEN) {
			throw new ConflictException("problem.action-closed",
					"This action was already " + ((this.status == ProblemActionStatus.DONE) ? "done" : "dropped")
							+ ". Ask for a new one if something more has to be done.");
		}
	}

	/** What the action asks for, as it reads inside a sentence: without a full stop at the end. */
	String named() {
		return withoutFullStop(this.description);
	}

	static String withoutFullStop(String text) {
		String plain = text.strip();
		while (plain.endsWith(".")) {
			plain = plain.substring(0, plain.length() - 1).stripTrailing();
		}
		return plain.isEmpty() ? text : plain;
	}

	boolean isOpen() {
		return this.status == ProblemActionStatus.OPEN;
	}

	/** Whether the action is still open after the day it was due. */
	boolean isOverdue(LocalDate today) {
		return isOpen() && this.dueOn.isBefore(today);
	}

	UUID getProblemId() {
		return this.problemId;
	}

	String getDescription() {
		return this.description;
	}

	UUID getAssignedTo() {
		return this.assignedTo;
	}

	LocalDate getDueOn() {
		return this.dueOn;
	}

	ProblemActionStatus getStatus() {
		return this.status;
	}

	UUID getAddedBy() {
		return this.addedBy;
	}

	Instant getClosedAt() {
		return this.closedAt;
	}

	UUID getClosedBy() {
		return this.closedBy;
	}

	String getClosedNote() {
		return this.closedNote;
	}

}
