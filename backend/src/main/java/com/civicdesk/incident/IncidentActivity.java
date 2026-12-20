package com.civicdesk.incident;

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
 * One thing that happened to an incident: who did it, when, and what changed or was said.
 * Together these entries are the incident's timeline. They are written once and never
 * altered.
 */
@Entity
@Immutable
@Table(name = "incident_activity")
class IncidentActivity {

	/** As much as an entry holds. What is longer is cut short; the incident itself has all of it. */
	private static final int NOTE_LENGTH = 4000;

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", updatable = false, nullable = false)
	private UUID id;

	@TenantId
	@Column(name = "institution_id", updatable = false, nullable = false)
	private UUID institutionId;

	@Column(name = "incident_id", updatable = false, nullable = false)
	private UUID incidentId;

	@Enumerated(EnumType.STRING)
	@Column(name = "activity_type", updatable = false, nullable = false, length = 30)
	private IncidentActivityType type;

	@Column(name = "actor", updatable = false, nullable = false)
	private UUID actor;

	@Column(name = "occurred_at", updatable = false, nullable = false)
	private Instant occurredAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "from_status", updatable = false, length = 20)
	private IncidentStatus fromStatus;

	@Enumerated(EnumType.STRING)
	@Column(name = "to_status", updatable = false, length = 20)
	private IncidentStatus toStatus;

	@Column(name = "note", updatable = false, length = NOTE_LENGTH)
	private String note;

	protected IncidentActivity() {
	}

	/**
	 * @param actor the membership of whoever did it
	 * @param note what there is to say about it, such as what changed; may be absent when the
	 * kind of entry says it all
	 */
	static IncidentActivity of(UUID incidentId, IncidentActivityType type, UUID actor, String note) {
		IncidentActivity activity = new IncidentActivity();
		activity.incidentId = incidentId;
		activity.type = type;
		activity.actor = actor;
		activity.occurredAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
		String said = Incident.tidy(note);
		activity.note = (said != null && said.length() > NOTE_LENGTH) ? said.substring(0, NOTE_LENGTH - 1) + "…" : said;
		return activity;
	}

	/** @param actor the membership of whoever wrote the incident down */
	static IncidentActivity recorded(UUID incidentId, UUID actor) {
		IncidentActivity activity = of(incidentId, IncidentActivityType.RECORDED, actor, null);
		activity.toStatus = IncidentStatus.OPEN;
		return activity;
	}

	/** @param note what was written about the move, or the resolution */
	static IncidentActivity statusChanged(UUID incidentId, UUID actor, IncidentStatus from, IncidentStatus to,
			String note) {
		IncidentActivity activity = of(incidentId, IncidentActivityType.STATUS_CHANGED, actor, note);
		activity.fromStatus = from;
		activity.toStatus = to;
		return activity;
	}

	UUID getId() {
		return this.id;
	}

	UUID getIncidentId() {
		return this.incidentId;
	}

	IncidentActivityType getType() {
		return this.type;
	}

	UUID getActor() {
		return this.actor;
	}

	Instant getOccurredAt() {
		return this.occurredAt;
	}

	IncidentStatus getFromStatus() {
		return this.fromStatus;
	}

	IncidentStatus getToStatus() {
		return this.toStatus;
	}

	String getNote() {
		return this.note;
	}

}
