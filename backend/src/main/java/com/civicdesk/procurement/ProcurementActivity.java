package com.civicdesk.procurement;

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
 * One thing that happened to a procurement request: who did it, when, and what changed or was said.
 * Together these entries are the request's timeline. They are written once and never
 * altered.
 */
@Entity
@Immutable
@Table(name = "procurement_activity")
class ProcurementActivity {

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

	@Column(name = "request_id", updatable = false, nullable = false)
	private UUID requestId;

	@Enumerated(EnumType.STRING)
	@Column(name = "activity_type", updatable = false, nullable = false, length = 30)
	private ProcurementActivityType type;

	@Column(name = "actor", updatable = false, nullable = false)
	private UUID actor;

	@Column(name = "occurred_at", updatable = false, nullable = false)
	private Instant occurredAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "from_status", updatable = false, length = 20)
	private ProcurementStatus fromStatus;

	@Enumerated(EnumType.STRING)
	@Column(name = "to_status", updatable = false, length = 20)
	private ProcurementStatus toStatus;

	@Column(name = "note", updatable = false, length = NOTE_LENGTH)
	private String note;

	protected ProcurementActivity() {
	}

	/**
	 * @param actor the membership of whoever did it
	 * @param note what there is to say about it, such as what changed; may be absent when the
	 * kind of entry says it all
	 */
	static ProcurementActivity of(UUID requestId, ProcurementActivityType type, UUID actor, String note) {
		ProcurementActivity activity = new ProcurementActivity();
		activity.requestId = requestId;
		activity.type = type;
		activity.actor = actor;
		activity.occurredAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
		String said = ProcurementRequest.tidy(note);
		activity.note = (said != null && said.length() > NOTE_LENGTH) ? said.substring(0, NOTE_LENGTH - 1) + "…" : said;
		return activity;
	}

	/** @param actor the membership of whoever wrote the request down */
	static ProcurementActivity recorded(UUID requestId, UUID actor) {
		ProcurementActivity activity = of(requestId, ProcurementActivityType.RECORDED, actor, null);
		activity.toStatus = ProcurementStatus.DRAFT;
		return activity;
	}

	/** @param note what was written about the move */
	static ProcurementActivity statusChanged(UUID requestId, UUID actor, ProcurementStatus from, ProcurementStatus to,
			String note) {
		ProcurementActivity activity = of(requestId, ProcurementActivityType.STATUS_CHANGED, actor, note);
		activity.fromStatus = from;
		activity.toStatus = to;
		return activity;
	}

	UUID getId() {
		return this.id;
	}

	UUID getRequestId() {
		return this.requestId;
	}

	ProcurementActivityType getType() {
		return this.type;
	}

	UUID getActor() {
		return this.actor;
	}

	Instant getOccurredAt() {
		return this.occurredAt;
	}

	ProcurementStatus getFromStatus() {
		return this.fromStatus;
	}

	ProcurementStatus getToStatus() {
		return this.toStatus;
	}

	String getNote() {
		return this.note;
	}

}
