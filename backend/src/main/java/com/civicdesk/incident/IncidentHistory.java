package com.civicdesk.incident;

import java.util.UUID;

import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import com.civicdesk.shared.audit.AuditTrail;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/**
 * The history of an incident: what is shown on the record itself as its timeline. Whatever is
 * added to it is written to the institution's audit log too, in the same transaction, so the
 * two cannot tell different stories.
 */
@Component
class IncidentHistory {

	private final IncidentActivityRepository activities;

	private final IncidentRepository records;

	private final AuditTrail audit;

	IncidentHistory(IncidentActivityRepository activities, IncidentRepository records, AuditTrail audit) {
		this.activities = activities;
		this.records = records;
		this.audit = audit;
	}

	/** Adds to the history, and writes the same to the audit log. */
	IncidentActivity save(IncidentActivity activity) {
		return written(this.activities.save(activity));
	}

	/** As {@link #save}, for a caller that shows the new entry straight away. */
	IncidentActivity saveAndFlush(IncidentActivity activity) {
		return written(this.activities.saveAndFlush(activity));
	}

	private IncidentActivity written(IncidentActivity activity) {
		Incident record = this.records.findById(activity.getIncidentId()).orElseThrow();
		this.audit.record(AuditEntry.of(AuditArea.INCIDENT, activity.getType(), record.getId(),
				record.getIncidentNumber(), detail(activity), activity.getActor()));
		return activity;
	}

	Page<IncidentActivity> findByIncidentId(UUID incidentId, Pageable pageable) {
		return this.activities.findByIncidentId(incidentId, pageable);
	}

	/** What the line adds to the name of the action: the stages it moved between, and the note. */
	private static String detail(IncidentActivity activity) {
		StringBuilder detail = new StringBuilder();
		if (activity.getFromStatus() != null && activity.getToStatus() != null) {
			detail.append(AuditEntry.words(activity.getFromStatus()))
				.append(" to ")
				.append(AuditEntry.words(activity.getToStatus()));
		}
		if (activity.getNote() != null && !activity.getNote().isBlank()) {
			detail.append((detail.length() > 0) ? ". " : "").append(activity.getNote().strip());
		}
		return detail.toString();
	}
}
