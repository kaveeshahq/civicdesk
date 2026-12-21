package com.civicdesk.problem;

import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * Says that a problem is behind a case: one of the reports the trouble led to. The
 * case is referred to by its id only; it belongs to another module.
 *
 * <p>A link made by mistake is taken off, not deleted: it stays, marked with who removed it
 * and when.
 */
@Entity
@Table(name = "problem_case")
class ProblemCase extends InstitutionScopedEntity {

	@Column(name = "problem_id", updatable = false, nullable = false)
	private UUID problemId;

	@Column(name = "case_id", updatable = false, nullable = false)
	private UUID caseId;

	@Column(name = "linked_by", updatable = false, nullable = false)
	private UUID linkedBy;

	@Column(name = "removed_by")
	private UUID removedBy;

	@Column(name = "removed_at")
	private Instant removedAt;

	protected ProblemCase() {
	}

	/** @param linkedBy the membership of whoever made the link */
	static ProblemCase between(UUID problemId, UUID caseId, UUID linkedBy) {
		ProblemCase link = new ProblemCase();
		link.problemId = problemId;
		link.caseId = caseId;
		link.linkedBy = linkedBy;
		return link;
	}

	/** @param removedBy the membership of whoever took the link off */
	void remove(UUID removedBy, Instant now) {
		this.removedBy = removedBy;
		this.removedAt = now;
	}

	UUID getProblemId() {
		return this.problemId;
	}

	UUID getCaseId() {
		return this.caseId;
	}

}
