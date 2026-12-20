package com.civicdesk.incident;

import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * Says that a case is part of an incident: one of the reports of the people it affected. The
 * case is referred to by its id only; it belongs to another module.
 *
 * <p>A link made by mistake is taken off, not deleted: it stays, marked with who removed it
 * and when.
 */
@Entity
@Table(name = "incident_case")
class IncidentCase extends InstitutionScopedEntity {

	@Column(name = "incident_id", updatable = false, nullable = false)
	private UUID incidentId;

	@Column(name = "case_id", updatable = false, nullable = false)
	private UUID caseId;

	@Column(name = "linked_by", updatable = false, nullable = false)
	private UUID linkedBy;

	@Column(name = "removed_by")
	private UUID removedBy;

	@Column(name = "removed_at")
	private Instant removedAt;

	protected IncidentCase() {
	}

	/** @param linkedBy the membership of whoever made the link */
	static IncidentCase between(UUID incidentId, UUID caseId, UUID linkedBy) {
		IncidentCase link = new IncidentCase();
		link.incidentId = incidentId;
		link.caseId = caseId;
		link.linkedBy = linkedBy;
		return link;
	}

	/** @param removedBy the membership of whoever took the link off */
	void remove(UUID removedBy, Instant now) {
		this.removedBy = removedBy;
		this.removedAt = now;
	}

	UUID getIncidentId() {
		return this.incidentId;
	}

	UUID getCaseId() {
		return this.caseId;
	}

}
