package com.civicdesk.audit;

import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.audit.PlatformAuditAction;
import com.civicdesk.shared.audit.PlatformAuditEntry;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;

/**
 * One line of the platform's own audit log. It belongs to no institution, and nothing about
 * it can change once it is written.
 */
@Entity
@Table(name = "platform_audit_event")
class PlatformAuditEvent {

	static final int REFERENCE_LENGTH = 254;

	static final int ADDRESS_LENGTH = 45;

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", updatable = false, nullable = false)
	private UUID id;

	@Column(name = "occurred_at", updatable = false, nullable = false)
	private Instant occurredAt;

	@Column(name = "actor", updatable = false)
	private UUID actor;

	@Enumerated(EnumType.STRING)
	@Column(name = "action", updatable = false, nullable = false)
	private PlatformAuditAction action;

	@Enumerated(EnumType.STRING)
	@Column(name = "subject_type", updatable = false)
	private PlatformAuditEntry.SubjectType subjectType;

	@Column(name = "subject_id", updatable = false)
	private UUID subjectId;

	@Column(name = "subject_reference", updatable = false)
	private String subjectReference;

	@Column(name = "summary", updatable = false, nullable = false)
	private String summary;

	@Column(name = "ip_address", updatable = false)
	private String ipAddress;

	protected PlatformAuditEvent() {
	}

	static PlatformAuditEvent of(PlatformAuditEntry entry, Instant occurredAt) {
		PlatformAuditEvent event = new PlatformAuditEvent();
		event.occurredAt = occurredAt;
		event.actor = entry.actor();
		event.action = entry.action();
		if (entry.subject() != null) {
			event.subjectType = entry.subject().type();
			event.subjectId = entry.subject().id();
			event.subjectReference = AuditEvent.cut(entry.subject().reference(), REFERENCE_LENGTH);
		}
		event.summary = AuditEvent.cut(entry.summary().strip(), AuditEvent.SUMMARY_LENGTH);
		event.ipAddress = AuditEvent.cut(entry.ipAddress(), ADDRESS_LENGTH);
		return event;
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

	PlatformAuditAction getAction() {
		return this.action;
	}

	PlatformAuditEntry.SubjectType getSubjectType() {
		return this.subjectType;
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

	String getIpAddress() {
		return this.ipAddress;
	}

}
