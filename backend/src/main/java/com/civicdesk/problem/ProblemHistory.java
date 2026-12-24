package com.civicdesk.problem;

import java.util.UUID;

import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import com.civicdesk.shared.audit.AuditTrail;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/**
 * The history of a problem: what is shown on the record itself as its timeline. Whatever is
 * added to it is written to the institution's audit log too, in the same transaction, so the
 * two cannot tell different stories.
 */
@Component
class ProblemHistory {

	private final ProblemActivityRepository activities;

	private final ProblemRepository records;

	private final AuditTrail audit;

	ProblemHistory(ProblemActivityRepository activities, ProblemRepository records, AuditTrail audit) {
		this.activities = activities;
		this.records = records;
		this.audit = audit;
	}

	/** Adds to the history, and writes the same to the audit log. */
	ProblemActivity save(ProblemActivity activity) {
		return written(this.activities.save(activity));
	}

	/** As {@link #save}, for a caller that shows the new entry straight away. */
	ProblemActivity saveAndFlush(ProblemActivity activity) {
		return written(this.activities.saveAndFlush(activity));
	}

	private ProblemActivity written(ProblemActivity activity) {
		Problem record = this.records.findById(activity.getProblemId()).orElseThrow();
		this.audit.record(AuditEntry.of(AuditArea.PROBLEM, activity.getType(), record.getId(),
				record.getProblemNumber(), detail(activity), activity.getActor()));
		return activity;
	}

	Page<ProblemActivity> findByProblemId(UUID problemId, Pageable pageable) {
		return this.activities.findByProblemId(problemId, pageable);
	}

	/** What the line adds to the name of the action: the stages it moved between, and the note. */
	private static String detail(ProblemActivity activity) {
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
