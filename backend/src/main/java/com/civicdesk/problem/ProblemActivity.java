package com.civicdesk.problem;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/**
 * One thing that happened to a problem: who did it, when, and what changed or was said.
 * Together these entries are the problem's timeline. They are written once and never
 * altered.
 */
@Entity
@Immutable
@Table(name = "problem_activity")
class ProblemActivity {

	/** As much as an entry holds. What is longer is cut short. */
	private static final int NOTE_LENGTH = 4000;

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", updatable = false, nullable = false)
	private UUID id;

	@TenantId
	@Column(name = "institution_id", updatable = false, nullable = false)
	private UUID institutionId;

	@Column(name = "problem_id", updatable = false, nullable = false)
	private UUID problemId;

	@Enumerated(EnumType.STRING)
	@Column(name = "activity_type", updatable = false, nullable = false, length = 30)
	private ProblemActivityType type;

	@Column(name = "actor", updatable = false, nullable = false)
	private UUID actor;

	@Column(name = "occurred_at", updatable = false, nullable = false)
	private Instant occurredAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "from_status", updatable = false, length = 20)
	private ProblemStatus fromStatus;

	@Enumerated(EnumType.STRING)
	@Column(name = "to_status", updatable = false, length = 20)
	private ProblemStatus toStatus;

	@Column(name = "note", updatable = false, length = NOTE_LENGTH)
	private String note;

	protected ProblemActivity() {
	}

	/**
	 * @param actor the membership of whoever did it
	 * @param note what there is to say about it, such as what changed; may be absent when the
	 * kind of entry says it all
	 */
	static ProblemActivity of(UUID problemId, ProblemActivityType type, UUID actor, String note) {
		ProblemActivity activity = new ProblemActivity();
		activity.problemId = problemId;
		activity.type = type;
		activity.actor = actor;
		activity.occurredAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
		String said = Problem.tidy(note);
		activity.note = (said != null && said.length() > NOTE_LENGTH) ? said.substring(0, NOTE_LENGTH - 1) + "…" : said;
		return activity;
	}

	/** @param actor the membership of whoever wrote the problem down */
	static ProblemActivity recorded(UUID problemId, UUID actor) {
		ProblemActivity activity = of(problemId, ProblemActivityType.RECORDED, actor, null);
		activity.toStatus = ProblemStatus.OPEN;
		return activity;
	}

	/** @param note what was written about the move, or the resolution */
	static ProblemActivity statusChanged(UUID problemId, UUID actor, ProblemStatus from, ProblemStatus to,
			String note) {
		ProblemActivity activity = of(problemId, ProblemActivityType.STATUS_CHANGED, actor, note);
		activity.fromStatus = from;
		activity.toStatus = to;
		return activity;
	}

	UUID getId() {
		return this.id;
	}

	UUID getProblemId() {
		return this.problemId;
	}

	ProblemActivityType getType() {
		return this.type;
	}

	UUID getActor() {
		return this.actor;
	}

	Instant getOccurredAt() {
		return this.occurredAt;
	}

	ProblemStatus getFromStatus() {
		return this.fromStatus;
	}

	ProblemStatus getToStatus() {
		return this.toStatus;
	}

	String getNote() {
		return this.note;
	}

}
