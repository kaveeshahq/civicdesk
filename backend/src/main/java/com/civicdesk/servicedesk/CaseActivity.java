package com.civicdesk.servicedesk;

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
 * One thing that happened to a case: who did it, when, and what changed. Together these
 * entries are the case's history and its timeline. They are written once and never altered.
 */
@Entity
@Immutable
@Table(name = "service_case_activity")
class CaseActivity {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", updatable = false, nullable = false)
	private UUID id;

	@TenantId
	@Column(name = "institution_id", updatable = false, nullable = false)
	private UUID institutionId;

	@Column(name = "case_id", updatable = false, nullable = false)
	private UUID caseId;

	@Enumerated(EnumType.STRING)
	@Column(name = "activity_type", updatable = false, nullable = false, length = 30)
	private CaseActivityType type;

	@Column(name = "actor", updatable = false, nullable = false)
	private UUID actor;

	@Column(name = "occurred_at", updatable = false, nullable = false)
	private Instant occurredAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "from_status", updatable = false, length = 30)
	private CaseStatus fromStatus;

	@Enumerated(EnumType.STRING)
	@Column(name = "to_status", updatable = false, length = 30)
	private CaseStatus toStatus;

	@Column(name = "from_assignee", updatable = false)
	private UUID fromAssignee;

	@Column(name = "to_assignee", updatable = false)
	private UUID toAssignee;

	@Column(name = "note", updatable = false, length = 4000)
	private String note;

	protected CaseActivity() {
	}

	private static CaseActivity of(UUID caseId, CaseActivityType type, UUID actor) {
		CaseActivity activity = new CaseActivity();
		activity.caseId = caseId;
		activity.type = type;
		activity.actor = actor;
		activity.occurredAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
		return activity;
	}

	/** @param actor the membership of whoever reported the case */
	static CaseActivity reported(UUID caseId, UUID actor) {
		CaseActivity activity = of(caseId, CaseActivityType.REPORTED, actor);
		activity.toStatus = CaseStatus.REPORTED;
		return activity;
	}

	static CaseActivity detailsChanged(UUID caseId, UUID actor) {
		return of(caseId, CaseActivityType.DETAILS_CHANGED, actor);
	}

	/** @param note what the person moving the case wrote about it, if anything */
	static CaseActivity statusChanged(UUID caseId, UUID actor, CaseStatus from, CaseStatus to, String note) {
		CaseActivity activity = of(caseId, CaseActivityType.STATUS_CHANGED, actor);
		activity.fromStatus = from;
		activity.toStatus = to;
		activity.note = (note == null || note.isBlank()) ? null : note.strip();
		return activity;
	}

	/** @param to who the case was given to, or {@code null} if it was taken away from everyone */
	static CaseActivity assigned(UUID caseId, UUID actor, UUID from, UUID to) {
		CaseActivity activity = of(caseId, CaseActivityType.ASSIGNED, actor);
		activity.fromAssignee = from;
		activity.toAssignee = to;
		return activity;
	}

	/** @param nextAction the new note, or {@code null} if it was cleared */
	static CaseActivity nextActionChanged(UUID caseId, UUID actor, String nextAction) {
		CaseActivity activity = of(caseId, CaseActivityType.NEXT_ACTION_CHANGED, actor);
		activity.note = nextAction;
		return activity;
	}

	/** @param text what the person wrote; must say something */
	static CaseActivity commented(UUID caseId, UUID actor, String text) {
		if (text == null || text.isBlank()) {
			throw new IllegalArgumentException("A comment must say something.");
		}
		CaseActivity activity = of(caseId, CaseActivityType.COMMENT, actor);
		activity.note = text.strip();
		return activity;
	}

	/**
	 * Something happened to a letter that concerns the case.
	 * @param type one of the {@code LETTER_} kinds
	 * @param description the letter and what happened, in words
	 */
	static CaseActivity letter(UUID caseId, CaseActivityType type, UUID actor, String description) {
		CaseActivity activity = of(caseId, type, actor);
		activity.note = description;
		return activity;
	}

	/**
	 * Something happened to an equipment transfer that belongs to the case.
	 * @param type one of the {@code TRANSFER_} kinds
	 * @param description the transfer and what happened, in words
	 */
	static CaseActivity transfer(UUID caseId, CaseActivityType type, UUID actor, String description) {
		CaseActivity activity = of(caseId, type, actor);
		activity.note = description;
		return activity;
	}

	/**
	 * Something happened to the incident the case is part of.
	 * @param type one of the {@code INCIDENT_} kinds
	 * @param description the incident and what happened, in words
	 */
	static CaseActivity incident(UUID caseId, CaseActivityType type, UUID actor, String description) {
		CaseActivity activity = of(caseId, type, actor);
		activity.note = description;
		return activity;
	}

	/**
	 * Something happened to a procurement request that came from the case.
	 * @param type one of the {@code PROCUREMENT_} kinds
	 * @param description the request and what happened, in words
	 */
	static CaseActivity procurement(UUID caseId, CaseActivityType type, UUID actor, String description) {
		CaseActivity activity = of(caseId, type, actor);
		activity.note = description;
		return activity;
	}

	UUID getId() {
		return this.id;
	}

	UUID getCaseId() {
		return this.caseId;
	}

	CaseActivityType getType() {
		return this.type;
	}

	UUID getActor() {
		return this.actor;
	}

	Instant getOccurredAt() {
		return this.occurredAt;
	}

	CaseStatus getFromStatus() {
		return this.fromStatus;
	}

	CaseStatus getToStatus() {
		return this.toStatus;
	}

	UUID getFromAssignee() {
		return this.fromAssignee;
	}

	UUID getToAssignee() {
		return this.toAssignee;
	}

	String getNote() {
		return this.note;
	}

}
