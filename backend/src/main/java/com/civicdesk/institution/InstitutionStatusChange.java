package com.civicdesk.institution;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * One entry in an institution's status history: what changed, who changed it, when, and why.
 * Entries are written once and never altered.
 */
@Entity
@Immutable
@Table(name = "institution_status_change")
@EntityListeners(AuditingEntityListener.class)
class InstitutionStatusChange {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", updatable = false, nullable = false)
	private UUID id;

	@Column(name = "institution_id", updatable = false, nullable = false)
	private UUID institutionId;

	@Enumerated(EnumType.STRING)
	@Column(name = "from_status", updatable = false, nullable = false, length = 20)
	private InstitutionStatus fromStatus;

	@Enumerated(EnumType.STRING)
	@Column(name = "to_status", updatable = false, nullable = false, length = 20)
	private InstitutionStatus toStatus;

	@Column(name = "reason", updatable = false, length = 500)
	private String reason;

	@CreatedDate
	@Column(name = "changed_at", updatable = false, nullable = false)
	private Instant changedAt;

	@CreatedBy
	@Column(name = "changed_by", updatable = false, nullable = false)
	private UUID changedBy;

	protected InstitutionStatusChange() {
	}

	static InstitutionStatusChange of(UUID institutionId, InstitutionStatus from, InstitutionStatus to,
			String reason) {
		InstitutionStatusChange change = new InstitutionStatusChange();
		change.institutionId = institutionId;
		change.fromStatus = from;
		change.toStatus = to;
		change.reason = (reason == null || reason.isBlank()) ? null : reason.strip();
		return change;
	}

	UUID getId() {
		return this.id;
	}

	InstitutionStatus getFromStatus() {
		return this.fromStatus;
	}

	InstitutionStatus getToStatus() {
		return this.toStatus;
	}

	String getReason() {
		return this.reason;
	}

	Instant getChangedAt() {
		return this.changedAt;
	}

	UUID getChangedBy() {
		return this.changedBy;
	}

}
