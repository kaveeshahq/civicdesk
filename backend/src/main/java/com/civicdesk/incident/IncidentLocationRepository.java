package com.civicdesk.incident;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every query here is limited to the current institution automatically, and looks only at
 * locations that are still on their incident.
 */
@Transactional(readOnly = true)
interface IncidentLocationRepository extends JpaRepository<IncidentLocation, UUID> {

	List<IncidentLocation> findByIncidentIdAndRemovedAtIsNull(UUID incidentId);

	List<IncidentLocation> findByIncidentIdInAndRemovedAtIsNull(Collection<UUID> incidentIds);

}
