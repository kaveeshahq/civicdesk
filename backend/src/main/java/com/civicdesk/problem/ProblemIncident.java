package com.civicdesk.problem;

import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * Says that a problem is behind an incident: one of the times the trouble showed. The
 * incident is referred to by its id only; it belongs to another module.
 *
 * <p>A link made by mistake is taken off, not deleted: it stays, marked with who removed it
 * and when.
 */
@Entity
@Table(name = "problem_incident")
class ProblemIncident extends InstitutionScopedEntity {

	@Column(name = "problem_id", updatable = false, nullable = false)
	private UUID problemId;

	@Column(name = "incident_id", updatable = false, nullable = false)
	private UUID incidentId;

	@Column(name = "linked_by", updatable = false, nullable = false)
	private UUID linkedBy;

	@Column(name = "removed_by")
	private UUID removedBy;

	@Column(name = "removed_at")
	private Instant removedAt;

	protected ProblemIncident() {
	}

	/** @param linkedBy the membership of whoever made the link */
	static ProblemIncident between(UUID problemId, UUID incidentId, UUID linkedBy) {
		ProblemIncident link = new ProblemIncident();
		link.problemId = problemId;
		link.incidentId = incidentId;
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

	UUID getIncidentId() {
		return this.incidentId;
	}

}
