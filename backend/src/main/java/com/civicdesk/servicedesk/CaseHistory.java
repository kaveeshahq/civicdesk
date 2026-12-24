package com.civicdesk.servicedesk;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import com.civicdesk.shared.audit.AuditTrail;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/**
 * The history of a case: what is shown on the record itself as its timeline. Whatever is
 * added to it is written to the institution's audit log too, in the same transaction, so the
 * two cannot tell different stories.
 */
@Component
class CaseHistory {

	private final CaseActivityRepository activities;

	private final ServiceCaseRepository records;

	private final AuditTrail audit;

	private final MemberDirectory members;

	CaseHistory(CaseActivityRepository activities, ServiceCaseRepository records, AuditTrail audit,
			MemberDirectory members) {
		this.activities = activities;
		this.records = records;
		this.audit = audit;
		this.members = members;
	}

	/** Adds to the history, and writes the same to the audit log. */
	CaseActivity save(CaseActivity activity) {
		CaseActivity saved = this.activities.save(activity);
		ServiceCase record = this.records.findById(activity.getCaseId()).orElseThrow();
		this.audit.record(AuditEntry.of(AuditArea.CASE, activity.getType(), record.getId(),
				record.getCaseNumber(), detail(activity), activity.getActor()));
		return saved;
	}

	Page<CaseActivity> findByCaseId(UUID caseId, Pageable pageable) {
		return this.activities.findByCaseId(caseId, pageable);
	}

	/** Whether the case has ever been moved to the given stage. */
	boolean existsByCaseIdAndToStatus(UUID caseId, CaseStatus toStatus) {
		return this.activities.existsByCaseIdAndToStatus(caseId, toStatus);
	}

	/** Which of the given cases have ever been moved to the given stage. */
	List<UUID> findCaseIdsEverMovedTo(Collection<UUID> caseIds, CaseStatus toStatus) {
		return this.activities.findCaseIdsEverMovedTo(caseIds, toStatus);
	}

	/** What the line adds to the name of the action: the stages, who it went to, the note. */
	private String detail(CaseActivity activity) {
		StringBuilder detail = new StringBuilder();
		if (activity.getFromStatus() != null && activity.getToStatus() != null) {
			detail.append(AuditEntry.words(activity.getFromStatus()))
				.append(" to ")
				.append(AuditEntry.words(activity.getToStatus()));
		}
		if (activity.getType() == CaseActivityType.ASSIGNED) {
			detail.append("from ").append(name(activity.getFromAssignee())).append(" to ")
				.append(name(activity.getToAssignee()));
		}
		if (activity.getNote() != null && !activity.getNote().isBlank()) {
			detail.append((detail.length() > 0) ? ". " : "").append(activity.getNote().strip());
		}
		return detail.toString();
	}

	private String name(UUID membershipId) {
		if (membershipId == null) {
			return "nobody";
		}
		return this.members.find(membershipId).map(MemberRef::displayName).orElse("a former member");
	}
}
