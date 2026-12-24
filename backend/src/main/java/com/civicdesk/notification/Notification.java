package com.civicdesk.notification;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/**
 * One notice in one member's inbox. Everything about it is fixed when it is written, except
 * whether the member has read it: the database lets the application change nothing else.
 */
@Entity
@Table(name = "notification")
class Notification {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", updatable = false, nullable = false)
	private UUID id;

	@TenantId
	@Column(name = "institution_id", updatable = false, nullable = false)
	private UUID institutionId;

	@Column(name = "recipient", updatable = false, nullable = false)
	private UUID recipient;

	@Enumerated(EnumType.STRING)
	@Column(name = "kind", updatable = false, nullable = false)
	private NotificationKind kind;

	@Enumerated(EnumType.STRING)
	@Column(name = "subject_type", updatable = false, nullable = false)
	private NotificationSubject subjectType;

	@Column(name = "subject_id", updatable = false, nullable = false)
	private UUID subjectId;

	@Column(name = "subject_reference", updatable = false, nullable = false)
	private String subjectReference;

	@Column(name = "subject_part_id", updatable = false)
	private UUID subjectPartId;

	@Column(name = "message", updatable = false, nullable = false)
	private String message;

	@Column(name = "actor", updatable = false)
	private UUID actor;

	@Column(name = "occurred_at", updatable = false, nullable = false)
	private Instant occurredAt;

	@Column(name = "read_at")
	private Instant readAt;

	protected Notification() {
	}

	/**
	 * @param actor whoever did what the notice tells of; {@code null} for a reminder
	 */
	static Notification of(Notice notice, UUID recipient, UUID actor, Instant occurredAt) {
		Notification notification = new Notification();
		notification.recipient = recipient;
		notification.kind = notice.kind();
		notification.subjectType = notice.subject();
		notification.subjectId = notice.subjectId();
		notification.subjectReference = notice.reference();
		notification.subjectPartId = notice.partId();
		notification.message = notice.message();
		notification.actor = actor;
		notification.occurredAt = occurredAt;
		return notification;
	}

	/** Marks it as read. Reading it again changes nothing: it keeps when it was first read. */
	void read(Instant now) {
		if (this.readAt == null) {
			this.readAt = now;
		}
	}

	UUID getId() {
		return this.id;
	}

	UUID getRecipient() {
		return this.recipient;
	}

	NotificationKind getKind() {
		return this.kind;
	}

	NotificationSubject getSubjectType() {
		return this.subjectType;
	}

	UUID getSubjectId() {
		return this.subjectId;
	}

	String getSubjectReference() {
		return this.subjectReference;
	}

	UUID getSubjectPartId() {
		return this.subjectPartId;
	}

	String getMessage() {
		return this.message;
	}

	UUID getActor() {
		return this.actor;
	}

	Instant getOccurredAt() {
		return this.occurredAt;
	}

	Instant getReadAt() {
		return this.readAt;
	}

}
