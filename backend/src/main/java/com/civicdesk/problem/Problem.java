package com.civicdesk.problem;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * The cause behind trouble that keeps coming back, followed from the moment someone noticed
 * the pattern until something has been done so that it stops.
 *
 * <p>The rules of a problem live here: which stage can follow which, that a problem does not
 * claim to know its cause before the cause is identified and always says it afterwards, and
 * that a known issue tells people what to do meanwhile. The incidents and cases it is behind
 * and the actions taken about it are kept beside it, in records of their own.
 */
@Entity
@Table(name = "problem")
class Problem extends InstitutionScopedEntity {

	@Column(name = "problem_number", updatable = false, nullable = false, length = 20)
	private String problemNumber;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private ProblemStatus status;

	@Enumerated(EnumType.STRING)
	@Column(name = "category", nullable = false, length = 20)
	private ProblemCategory category;

	@Column(name = "title", nullable = false, length = 200)
	private String title;

	@Column(name = "description", nullable = false, length = 4000)
	private String description;

	@Column(name = "root_cause", length = 4000)
	private String rootCause;

	@Column(name = "workaround", length = 4000)
	private String workaround;

	@Column(name = "known_issue", nullable = false)
	private boolean knownIssue;

	@Column(name = "asset_id")
	private UUID assetId;

	@Column(name = "assigned_to", nullable = false)
	private UUID assignedTo;

	@Column(name = "recorded_by", updatable = false, nullable = false)
	private UUID recordedBy;

	@Column(name = "resolution", length = 4000)
	private String resolution;

	@Column(name = "withdrawn_reason", length = 500)
	private String withdrawnReason;

	protected Problem() {
	}

	/**
	 * Writes down a new problem. Whoever writes it down is responsible for it until it is
	 * given to someone else. A new problem does not yet say what its cause is.
	 * @param recordedBy the membership of whoever wrote it down
	 */
	static Problem record(String problemNumber, ProblemDetails details, UUID recordedBy) {
		if (problemNumber == null || recordedBy == null) {
			throw new IllegalArgumentException("A problem needs its number and who wrote it down.");
		}
		Problem problem = new Problem();
		problem.problemNumber = problemNumber;
		problem.status = ProblemStatus.OPEN;
		problem.recordedBy = recordedBy;
		problem.assignedTo = recordedBy;
		problem.apply(details);
		return problem;
	}

	/**
	 * Corrects what the problem says, and reports what changed.
	 * @param assetNumbers gives the number of an asset, for the list of changes
	 * @return each changed detail; empty if nothing changed
	 */
	List<String> changeDetails(ProblemDetails details, Function<UUID, String> assetNumbers) {
		requireOpen();
		Problem before = snapshot();
		apply(details);
		List<String> changes = new ArrayList<>();
		describe(changes, "Title", before.title, this.title);
		if (!Objects.equals(before.description, this.description)) {
			changes.add("Description changed");
		}
		describe(changes, "Category", before.category.label(), this.category.label());
		if (!Objects.equals(before.assetId, this.assetId)) {
			describe(changes, "Asset", (before.assetId != null) ? assetNumbers.apply(before.assetId) : null,
					(this.assetId != null) ? assetNumbers.apply(this.assetId) : null);
		}
		if (!Objects.equals(before.rootCause, this.rootCause)) {
			changes.add("Root cause reworded");
		}
		if (!Objects.equals(before.workaround, this.workaround)) {
			changes.add((before.workaround == null) ? "Workaround added"
					: (this.workaround == null) ? "Workaround removed" : "Workaround changed");
		}
		describe(changes, "Known issue", before.knownIssue ? "yes" : "no", this.knownIssue ? "yes" : "no");
		return changes;
	}

	private void apply(ProblemDetails details) {
		String heading = tidy(details.title());
		String account = tidy(details.description());
		if (heading == null || account == null || details.category() == null) {
			throw new IllegalArgumentException("A problem needs a title, a description and a category.");
		}
		String cause = tidy(details.rootCause());
		if (this.status.knowsCause() && cause == null) {
			throw new ConflictException("problem.root-cause-required",
					"The cause of " + this.problemNumber + " has been identified, so it must go on saying what it is."
							+ " Move it back to INVESTIGATING if the cause turned out to be something else.");
		}
		if (!this.status.knowsCause() && cause != null) {
			throw new ConflictException("problem.root-cause-too-early",
					"Say what the root cause is by moving the problem to IDENTIFIED.");
		}
		String meanwhile = tidy(details.workaround());
		if (details.knownIssue() && meanwhile == null) {
			throw new InvalidRequestException("problem.workaround-required",
					"A known issue tells people what to do meanwhile. Add the workaround.");
		}
		this.title = heading;
		this.description = account;
		this.category = details.category();
		this.assetId = details.assetId();
		this.rootCause = cause;
		this.workaround = meanwhile;
		this.knownIssue = details.knownIssue();
	}

	private Problem snapshot() {
		Problem copy = new Problem();
		copy.title = this.title;
		copy.description = this.description;
		copy.category = this.category;
		copy.assetId = this.assetId;
		copy.rootCause = this.rootCause;
		copy.workaround = this.workaround;
		copy.knownIssue = this.knownIssue;
		return copy;
	}

	/**
	 * Moves the problem to another stage.
	 *
	 * <p>Reaching {@code IDENTIFIED} for the first time needs the root cause; reaching
	 * {@code RESOLVED} needs what was done about it, and that no action is still open. Going
	 * back a stage needs a note saying why: back to {@code INVESTIGATING} takes back the root
	 * cause, back to {@code IDENTIFIED} takes back the resolution.
	 * @param note what there is to say about the move
	 * @param cause the root cause; used when identifying it
	 * @param fix what was done so that it will not happen again; used when resolving
	 * @param openActions how many actions are still to be done
	 * @return the stage it was at before
	 */
	ProblemStatus moveTo(ProblemStatus to, String note, String cause, String fix, long openActions) {
		requireOpen();
		ProblemStatus from = this.status;
		if (!from.next().contains(to)) {
			throw new ConflictException("problem.invalid-status-transition",
					"A problem that is " + from.inWords() + " cannot become " + to.inWords() + ". "
							+ (from.next().isEmpty() ? "Nothing more can be done to it."
									: "From here it can become: " + from.next()
										.stream()
										.map(ProblemStatus::name)
										.collect(Collectors.joining(", ")) + "."));
		}
		switch (to) {
			case INVESTIGATING -> {
				if (from == ProblemStatus.IDENTIFIED) {
					if (tidy(note) == null) {
						throw new InvalidRequestException("problem.note-required",
								"Say why the cause is being looked for again.");
					}
					this.rootCause = null;
				}
			}
			case IDENTIFIED -> {
				if (from == ProblemStatus.RESOLVED) {
					if (tidy(note) == null) {
						throw new InvalidRequestException("problem.note-required",
								"Say why the problem is not resolved after all.");
					}
					this.resolution = null;
					if (tidy(cause) != null) {
						this.rootCause = tidy(cause);
					}
				}
				else {
					if (tidy(cause) == null) {
						throw new InvalidRequestException("problem.root-cause-required",
								"Say what the root cause is before marking it as identified.");
					}
					this.rootCause = tidy(cause);
				}
			}
			case RESOLVED -> {
				if (tidy(fix) == null) {
					throw new InvalidRequestException("problem.resolution-required",
							"Say what was done about the cause before marking the problem as resolved.");
				}
				requireNoOpenActions(openActions, "resolved");
				this.resolution = tidy(fix);
			}
			case CLOSED -> requireNoOpenActions(openActions, "closed");
			default -> throw new IllegalStateException("Unexpected stage " + to);
		}
		this.status = to;
		return from;
	}

	private void requireNoOpenActions(long openActions, String what) {
		if (openActions > 0) {
			throw new ConflictException("problem.actions-open",
					this.problemNumber + " cannot be " + what + " while " + openActions
							+ ((openActions == 1) ? " action is" : " actions are")
							+ " still open. Mark each as done, or drop it with a reason.");
		}
	}

	/**
	 * Makes someone else responsible for the problem.
	 * @return whether this changed anything
	 */
	boolean assignTo(UUID membershipId) {
		requireOpen();
		if (membershipId == null) {
			throw new IllegalArgumentException("Somebody must be responsible for a problem.");
		}
		if (membershipId.equals(this.assignedTo)) {
			return false;
		}
		this.assignedTo = membershipId;
		return true;
	}

	/** Marks the problem as entered by mistake. It stays on record with the reason. */
	void withdraw(String reason) {
		requireOpen();
		String why = tidy(reason);
		if (why == null) {
			throw new IllegalArgumentException("Withdrawing a problem needs a reason.");
		}
		this.status = ProblemStatus.WITHDRAWN;
		this.withdrawnReason = why;
		// One entered by mistake is nothing for people to recognise.
		this.knownIssue = false;
	}

	/** Refuses if nothing more can be done to the problem. */
	void requireOpen() {
		if (this.status == ProblemStatus.CLOSED) {
			throw new ConflictException("problem.closed",
					this.problemNumber + " is closed. Nothing more can be changed on it.");
		}
		if (this.status == ProblemStatus.WITHDRAWN) {
			throw new ConflictException("problem.withdrawn",
					this.problemNumber + " was withdrawn as entered by mistake. Nothing more can be changed on it.");
		}
	}

	/** Refuses unless work on the problem is still going on: actions are asked for only then. */
	void requireBeingWorkedOn() {
		requireOpen();
		if (this.status == ProblemStatus.RESOLVED) {
			throw new ConflictException("problem.resolved", this.problemNumber
					+ " is resolved. Move it back to IDENTIFIED if something more has to be done about it.");
		}
	}

	/** The problem as people refer to it: "PRB-2026-0003: Core switch keeps failing". */
	String described() {
		return this.problemNumber + ": " + this.title;
	}

	private static void describe(List<String> changes, String what, String before, String after) {
		if (!Objects.equals(before, after)) {
			changes.add(what + ": " + ((before != null) ? before : "(none)") + " → "
					+ ((after != null) ? after : "(none)"));
		}
	}

	static String tidy(String text) {
		return (text == null || text.isBlank()) ? null : text.strip();
	}

	String getProblemNumber() {
		return this.problemNumber;
	}

	ProblemStatus getStatus() {
		return this.status;
	}

	ProblemCategory getCategory() {
		return this.category;
	}

	String getTitle() {
		return this.title;
	}

	String getDescription() {
		return this.description;
	}

	String getRootCause() {
		return this.rootCause;
	}

	String getWorkaround() {
		return this.workaround;
	}

	boolean isKnownIssue() {
		return this.knownIssue;
	}

	UUID getAssetId() {
		return this.assetId;
	}

	UUID getAssignedTo() {
		return this.assignedTo;
	}

	UUID getRecordedBy() {
		return this.recordedBy;
	}

	String getResolution() {
		return this.resolution;
	}

	String getWithdrawnReason() {
		return this.withdrawnReason;
	}

}
