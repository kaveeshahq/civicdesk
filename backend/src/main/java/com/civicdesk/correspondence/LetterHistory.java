package com.civicdesk.correspondence;

import java.util.UUID;

import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import com.civicdesk.shared.audit.AuditTrail;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/**
 * The history of a letter: what is shown on the record itself as its timeline. Whatever is
 * added to it is written to the institution's audit log too, in the same transaction, so the
 * two cannot tell different stories.
 */
@Component
class LetterHistory {

	private final LetterActivityRepository activities;

	private final LetterRepository records;

	private final AuditTrail audit;

	LetterHistory(LetterActivityRepository activities, LetterRepository records, AuditTrail audit) {
		this.activities = activities;
		this.records = records;
		this.audit = audit;
	}

	/** Adds to the history, and writes the same to the audit log. */
	LetterActivity save(LetterActivity activity) {
		LetterActivity saved = this.activities.save(activity);
		Letter record = this.records.findById(activity.getLetterId()).orElseThrow();
		this.audit.record(AuditEntry.of(AuditArea.LETTER, activity.getType(), record.getId(),
				record.getRegisterNumber(), detail(activity), activity.getActor()));
		return saved;
	}

	Page<LetterActivity> findByLetterId(UUID letterId, Pageable pageable) {
		return this.activities.findByLetterId(letterId, pageable);
	}

	/** What the line adds to the name of the action: the note, where there is one. */
	private static String detail(LetterActivity activity) {
		return activity.getNote();
	}
}
