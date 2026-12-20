package com.civicdesk.incident;

import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * Says that an incident affects a location. The location is referred to by its id only; it
 * belongs to another module.
 *
 * <p>A location that turns out not to be affected is taken off, not deleted: the row stays,
 * marked with who removed it and when.
 */
@Entity
@Table(name = "incident_location")
class IncidentLocation extends InstitutionScopedEntity {

	@Column(name = "incident_id", updatable = false, nullable = false)
	private UUID incidentId;

	@Column(name = "location_id", updatable = false, nullable = false)
	private UUID locationId;

	@Column(name = "added_by", updatable = false, nullable = false)
	private UUID addedBy;

	@Column(name = "removed_by")
	private UUID removedBy;

	@Column(name = "removed_at")
	private Instant removedAt;

	protected IncidentLocation() {
	}

	/** @param addedBy the membership of whoever said the location is affected */
	static IncidentLocation of(UUID incidentId, UUID locationId, UUID addedBy) {
		IncidentLocation affected = new IncidentLocation();
		affected.incidentId = incidentId;
		affected.locationId = locationId;
		affected.addedBy = addedBy;
		return affected;
	}

	/** @param removedBy the membership of whoever took the location off */
	void remove(UUID removedBy, Instant now) {
		this.removedBy = removedBy;
		this.removedAt = now;
	}

	UUID getIncidentId() {
		return this.incidentId;
	}

	UUID getLocationId() {
		return this.locationId;
	}

}
