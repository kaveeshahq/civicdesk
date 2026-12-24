package com.civicdesk.audit;

import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** One line of an institution's audit log. Nothing about it can change once it is written. */
@Entity
@Table(name = "audit_event")
class AuditEvent {

	static final int SUMMARY_LENGTH = 1000;

	static final int REFERENCE_LENGTH = 200;

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", updatable = false, nullable = false)
	private UUID id;

	@TenantId
	@Column(name = "institution_id", updatable = false, nullable = false)
	private UUID institutionId;

	@Column(name = "occurred_at", updatable = false, nullable = false)
	private Instant occurredAt;

	@Column(name = "actor", updatable = false)
	private UUID actor;

	@Enumerated(EnumType.STRING)
	@Column(name = "area", updatable = false, nullable = false)
	private AuditArea area;

	@Column(name = "action", updatable = false, nullable = false)
	private String action;

	@Column(name = "subject_id", updatable = false)
	private UUID subjectId;

	@Column(name = "subject_reference", updatable = false)
	private String subjectReference;

	@Column(name = "summary", updatable = false, nullable = false)
	private String summary;

	protected AuditEvent() {
	}

	static AuditEvent of(AuditEntry entry, Instant occurredAt) {
		AuditEvent event = new AuditEvent();
		event.occurredAt = occurredAt;
		event.actor = entry.actor();
		event.area = entry.area();
		event.action = entry.action();
		event.subjectId = entry.subjectId();
		event.subjectReference = cut(blankToNull(entry.reference()), REFERENCE_LENGTH);
		event.summary = cut(entry.summary().strip(), SUMMARY_LENGTH);
		return event;
	}

	/**
	 * Shortens what is too long for its column. A line that says most of what happened is
	 * worth more than none: an audit line is never refused for being wordy.
	 */
	static String cut(String text, int length) {
		if (text == null || text.length() <= length) {
			return text;
		}
		return text.substring(0, length - 1).stripTrailing() + "\u2026";
	}

	private static String blankToNull(String text) {
		return (text == null || text.isBlank()) ? null : text.strip();
	}

	UUID getId() {
		return this.id;
	}

	Instant getOccurredAt() {
		return this.occurredAt;
	}

	UUID getActor() {
		return this.actor;
	}

	AuditArea getArea() {
		return this.area;
	}

	String getAction() {
		return this.action;
	}

	UUID getSubjectId() {
		return this.subjectId;
	}

	String getSubjectReference() {
		return this.subjectReference;
	}

	String getSummary() {
		return this.summary;
	}

}
