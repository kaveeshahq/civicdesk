package com.civicdesk.procurement;

import java.util.UUID;

import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import com.civicdesk.shared.audit.AuditTrail;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/**
 * The history of a procurement request: what is shown on the record itself as its timeline. Whatever is
 * added to it is written to the institution's audit log too, in the same transaction, so the
 * two cannot tell different stories.
 */
@Component
class ProcurementHistory {

	private final ProcurementActivityRepository activities;

	private final ProcurementRequestRepository records;

	private final AuditTrail audit;

	ProcurementHistory(ProcurementActivityRepository activities, ProcurementRequestRepository records,
			AuditTrail audit) {
		this.activities = activities;
		this.records = records;
		this.audit = audit;
	}

	/** Adds to the history, and writes the same to the audit log. */
	ProcurementActivity save(ProcurementActivity activity) {
		ProcurementActivity saved = this.activities.save(activity);
		ProcurementRequest record = this.records.findById(activity.getRequestId()).orElseThrow();
		this.audit.record(AuditEntry.of(AuditArea.PROCUREMENT, activity.getType(), record.getId(),
				record.getRequestNumber(), detail(activity), activity.getActor()));
		return saved;
	}

	Page<ProcurementActivity> findByRequestId(UUID requestId, Pageable pageable) {
		return this.activities.findByRequestId(requestId, pageable);
	}

	/** What the line adds to the name of the action: the stages it moved between, and the note. */
	private static String detail(ProcurementActivity activity) {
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
