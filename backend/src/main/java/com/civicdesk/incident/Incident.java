package com.civicdesk.incident;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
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
 * One disruption of IT that affects many people, followed from the moment it began until
 * things work again and it is closed.
 *
 * <p>The rules of an incident live here: which stage can follow which, what has to be said to
 * get there, and that nothing can work again before it stopped working. Which locations it
 * affects and which cases are part of it are kept beside it, in records of their own.
 */
@Entity
@Table(name = "incident")
class Incident extends InstitutionScopedEntity {

	private static final DateTimeFormatter MINUTES = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

	@Column(name = "incident_number", updatable = false, nullable = false, length = 20)
	private String incidentNumber;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private IncidentStatus status;

	@Enumerated(EnumType.STRING)
	@Column(name = "category", nullable = false, length = 20)
	private IncidentCategory category;

	@Enumerated(EnumType.STRING)
	@Column(name = "severity", nullable = false, length = 20)
	private IncidentSeverity severity;

	@Column(name = "major", nullable = false)
	private boolean major;

	@Column(name = "title", nullable = false, length = 200)
	private String title;

	@Column(name = "description", nullable = false, length = 4000)
	private String description;

	@Column(name = "started_at", nullable = false)
	private Instant startedAt;

	@Column(name = "restored_at")
	private Instant restoredAt;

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

	protected Incident() {
	}

	/**
	 * Writes down a new incident. Whoever writes it down is responsible for it until it is
	 * given to someone else.
	 * @param recordedBy the membership of whoever wrote it down
	 * @param now the present moment; a disruption cannot begin after it
	 */
	static Incident record(String incidentNumber, IncidentDetails details, UUID recordedBy, Instant now) {
		if (incidentNumber == null || recordedBy == null) {
			throw new IllegalArgumentException("An incident needs its number and who wrote it down.");
		}
		Incident incident = new Incident();
		incident.incidentNumber = incidentNumber;
		incident.status = IncidentStatus.OPEN;
		incident.recordedBy = recordedBy;
		incident.assignedTo = recordedBy;
		incident.apply(details, (details.startedAt() != null) ? details.startedAt() : now, now);
		return incident;
	}

	/**
	 * Corrects what the incident says, and reports what changed.
	 * @param assetNumbers gives the number of an asset, for the list of changes
	 * @param zone the time zone the changes are told in
	 * @return each changed detail with its old and new value; empty if nothing changed
	 */
	List<String> changeDetails(IncidentDetails details, Function<UUID, String> assetNumbers, ZoneId zone,
			Instant now) {
		requireOpen();
		if (details.startedAt() == null) {
			throw new IllegalArgumentException("A correction says when the disruption began.");
		}
		Instant began = details.startedAt().truncatedTo(ChronoUnit.MICROS);
		if (this.restoredAt != null && began.isAfter(this.restoredAt)) {
			throw new ConflictException("incident.restored-before-started",
					"Things worked again at " + MINUTES.withZone(zone).format(this.restoredAt)
							+ ". The disruption cannot have begun after that.");
		}
		Incident before = snapshot();
		apply(details, began, now);
		List<String> changes = new ArrayList<>();
		describe(changes, "Title", before.title, this.title);
		if (!Objects.equals(before.description, this.description)) {
			changes.add("Description changed");
		}
		describe(changes, "Category", before.category.label(), this.category.label());
		describe(changes, "Severity", before.severity.label(), this.severity.label());
		describe(changes, "Major incident", before.major ? "yes" : "no", this.major ? "yes" : "no");
		describe(changes, "Began", MINUTES.withZone(zone).format(before.startedAt),
				MINUTES.withZone(zone).format(this.startedAt));
		if (!Objects.equals(before.assetId, this.assetId)) {
			describe(changes, "Asset", (before.assetId != null) ? assetNumbers.apply(before.assetId) : null,
					(this.assetId != null) ? assetNumbers.apply(this.assetId) : null);
		}
		// A change of less than a minute in when it began is still a change.
		if (changes.isEmpty() && !before.startedAt.equals(this.startedAt)) {
			changes.add("Began: corrected by less than a minute");
		}
		return changes;
	}

	private void apply(IncidentDetails details, Instant began, Instant now) {
		String heading = tidy(details.title());
		String account = tidy(details.description());
		if (heading == null || account == null || details.category() == null || details.severity() == null) {
			throw new IllegalArgumentException("An incident needs a title, a description, a category and a severity.");
		}
		Instant from = began.truncatedTo(ChronoUnit.MICROS);
		if (from.isAfter(now)) {
			throw new InvalidRequestException("incident.time-in-future",
					"A disruption cannot have begun in the future. Leave the time out for one that begins now.");
		}
		this.title = heading;
		this.description = account;
		this.category = details.category();
		this.severity = details.severity();
		this.major = details.major();
		this.startedAt = from;
		this.assetId = details.assetId();
	}

	private Incident snapshot() {
		Incident copy = new Incident();
		copy.title = this.title;
		copy.description = this.description;
		copy.category = this.category;
		copy.severity = this.severity;
		copy.major = this.major;
		copy.startedAt = this.startedAt;
		copy.assetId = this.assetId;
		return copy;
	}

	/**
	 * Moves the incident to another stage.
	 *
	 * <p>Reaching {@code MITIGATED} needs a note saying what the workaround is; reaching
	 * {@code RESOLVED} needs the resolution. Both say when things worked again: the moment
	 * given, or the one already recorded, or now. Going back to {@code INVESTIGATING} from
	 * either needs a note saying why, and takes back what was said about things working.
	 * @param note what there is to say about the move
	 * @param resolution what put it right; used when resolving
	 * @param restored when things worked again; used when mitigating or resolving
	 * @return the stage it was at before
	 */
	IncidentStatus moveTo(IncidentStatus to, String note, String resolution, Instant restored, Instant now) {
		requireOpen();
		IncidentStatus from = this.status;
		if (!from.next().contains(to)) {
			throw new ConflictException("incident.invalid-status-transition",
					"An incident that is " + from.inWords() + " cannot become " + to.inWords() + ". "
							+ (from.next().isEmpty() ? "Nothing more can be done to it."
									: "From here it can become: " + from.next()
										.stream()
										.map(IncidentStatus::name)
										.collect(Collectors.joining(", ")) + "."));
		}
		switch (to) {
			case INVESTIGATING -> {
				if (from.isRestored() && tidy(note) == null) {
					throw new InvalidRequestException("incident.note-required",
							"Say why the incident is being looked into again.");
				}
				this.restoredAt = null;
				this.resolution = null;
			}
			case MITIGATED -> {
				if (tidy(note) == null) {
					throw new InvalidRequestException("incident.note-required",
							"Say what was done so that things work again for now.");
				}
				this.restoredAt = worksAgainAt((restored != null) ? restored : now, now);
			}
			case RESOLVED -> {
				String fix = tidy(resolution);
				if (fix == null) {
					throw new InvalidRequestException("incident.resolution-required",
							"Say what put it right before marking the incident as resolved.");
				}
				// Things that already work by a workaround did not start working again just now.
				Instant since = (restored != null) ? restored : (this.restoredAt != null) ? this.restoredAt : now;
				this.restoredAt = worksAgainAt(since, now);
				this.resolution = fix;
			}
			default -> {
				// Closing changes nothing but the stage.
			}
		}
		this.status = to;
		return from;
	}

	private Instant worksAgainAt(Instant restored, Instant now) {
		Instant at = restored.truncatedTo(ChronoUnit.MICROS);
		if (at.isAfter(now)) {
			throw new InvalidRequestException("incident.time-in-future",
					"Things cannot have worked again in the future. Leave the time out if they work again now.");
		}
		if (at.isBefore(this.startedAt)) {
			throw new ConflictException("incident.restored-before-started",
					"Things cannot have worked again before the disruption began. Correct whichever time is wrong.");
		}
		return at;
	}

	/**
	 * Makes someone else responsible for the incident.
	 * @return whether this changed anything
	 */
	boolean assignTo(UUID membershipId) {
		requireOpen();
		if (membershipId == null) {
			throw new IllegalArgumentException("Somebody must be responsible for an incident.");
		}
		if (membershipId.equals(this.assignedTo)) {
			return false;
		}
		this.assignedTo = membershipId;
		return true;
	}

	/** Marks the incident as entered by mistake. It stays on record with the reason. */
	void withdraw(String reason) {
		requireOpen();
		String why = tidy(reason);
		if (why == null) {
			throw new IllegalArgumentException("Withdrawing an incident needs a reason.");
		}
		this.status = IncidentStatus.WITHDRAWN;
		this.withdrawnReason = why;
	}

	/** Refuses if nothing more can be done to the incident. */
	void requireOpen() {
		if (this.status == IncidentStatus.CLOSED) {
			throw new ConflictException("incident.closed",
					this.incidentNumber + " is closed. Nothing more can be changed on it.");
		}
		if (this.status == IncidentStatus.WITHDRAWN) {
			throw new ConflictException("incident.withdrawn",
					this.incidentNumber + " was withdrawn as entered by mistake. Nothing more can be changed on it.");
		}
	}

	/** How long things did not work, once they work again. */
	Duration downtime() {
		return (this.restoredAt != null) ? Duration.between(this.startedAt, this.restoredAt) : null;
	}

	/** The incident as people refer to it: "INC-2026-0003: Network down at Polonnaruwa". */
	String described() {
		return this.incidentNumber + ": " + this.title;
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

	String getIncidentNumber() {
		return this.incidentNumber;
	}

	IncidentStatus getStatus() {
		return this.status;
	}

	IncidentCategory getCategory() {
		return this.category;
	}

	IncidentSeverity getSeverity() {
		return this.severity;
	}

	boolean isMajor() {
		return this.major;
	}

	String getTitle() {
		return this.title;
	}

	String getDescription() {
		return this.description;
	}

	Instant getStartedAt() {
		return this.startedAt;
	}

	Instant getRestoredAt() {
		return this.restoredAt;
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
