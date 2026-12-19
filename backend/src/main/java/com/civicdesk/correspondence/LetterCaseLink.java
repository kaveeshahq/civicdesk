package com.civicdesk.correspondence;

import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * Says that a letter concerns a case. The case is referred to by its id only; it belongs to
 * another module.
 *
 * <p>A link made by mistake is taken off, not deleted: it stays, marked with who removed it
 * and when.
 */
@Entity
@Table(name = "letter_case_link")
class LetterCaseLink extends InstitutionScopedEntity {

	@Column(name = "letter_id", updatable = false, nullable = false)
	private UUID letterId;

	@Column(name = "case_id", updatable = false, nullable = false)
	private UUID caseId;

	@Column(name = "linked_by", updatable = false, nullable = false)
	private UUID linkedBy;

	@Column(name = "removed_by")
	private UUID removedBy;

	@Column(name = "removed_at")
	private Instant removedAt;

	protected LetterCaseLink() {
	}

	/** @param linkedBy the membership of whoever made the link */
	static LetterCaseLink between(UUID letterId, UUID caseId, UUID linkedBy) {
		LetterCaseLink link = new LetterCaseLink();
		link.letterId = letterId;
		link.caseId = caseId;
		link.linkedBy = linkedBy;
		return link;
	}

	/** @param removedBy the membership of whoever took the link off */
	void remove(UUID removedBy, Instant now) {
		this.removedBy = removedBy;
		this.removedAt = now;
	}

	UUID getLetterId() {
		return this.letterId;
	}

	UUID getCaseId() {
		return this.caseId;
	}

}
