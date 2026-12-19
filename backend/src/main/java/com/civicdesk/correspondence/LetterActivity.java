package com.civicdesk.correspondence;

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
 * One thing that happened to a letter's entry in the register: who did it, when, and what
 * changed. Together these are the entry's history. They are written once and never altered.
 */
@Entity
@Immutable
@Table(name = "letter_activity")
class LetterActivity {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", updatable = false, nullable = false)
	private UUID id;

	@TenantId
	@Column(name = "institution_id", updatable = false, nullable = false)
	private UUID institutionId;

	@Column(name = "letter_id", updatable = false, nullable = false)
	private UUID letterId;

	@Enumerated(EnumType.STRING)
	@Column(name = "activity_type", updatable = false, nullable = false, length = 30)
	private LetterActivityType type;

	@Column(name = "actor", updatable = false, nullable = false)
	private UUID actor;

	@Column(name = "occurred_at", updatable = false, nullable = false)
	private Instant occurredAt;

	@Column(name = "note", updatable = false, length = 4000)
	private String note;

	protected LetterActivity() {
	}

	private static LetterActivity of(UUID letterId, LetterActivityType type, UUID actor) {
		LetterActivity activity = new LetterActivity();
		activity.letterId = letterId;
		activity.type = type;
		activity.actor = actor;
		activity.occurredAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
		return activity;
	}

	/** @param actor the membership of whoever entered the letter in the register */
	static LetterActivity recorded(UUID letterId, UUID actor) {
		return of(letterId, LetterActivityType.RECORDED, actor);
	}

	/** @param whatChanged the details that changed, each with its old and new value */
	static LetterActivity detailsChanged(UUID letterId, UUID actor, String whatChanged) {
		LetterActivity activity = of(letterId, LetterActivityType.DETAILS_CHANGED, actor);
		activity.note = whatChanged;
		return activity;
	}

	/**
	 * Any other kind of entry.
	 * @param note what there is to say about it: how and when the letter left, why the entry
	 * was withdrawn, or which case it was linked to
	 */
	static LetterActivity noted(UUID letterId, LetterActivityType type, UUID actor, String note) {
		LetterActivity activity = of(letterId, type, actor);
		activity.note = note;
		return activity;
	}

	UUID getId() {
		return this.id;
	}

	UUID getLetterId() {
		return this.letterId;
	}

	LetterActivityType getType() {
		return this.type;
	}

	UUID getActor() {
		return this.actor;
	}

	Instant getOccurredAt() {
		return this.occurredAt;
	}

	String getNote() {
		return this.note;
	}

}
