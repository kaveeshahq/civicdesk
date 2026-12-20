package com.civicdesk.incident;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every query here is limited to the current institution automatically, and looks only at
 * links that are still in place.
 */
@Transactional(readOnly = true)
interface IncidentCaseRepository extends JpaRepository<IncidentCase, UUID> {

	/** The incident a case is part of, if any. There is at most one. */
	Optional<IncidentCase> findByCaseIdAndRemovedAtIsNull(UUID caseId);

	/** In the order the cases were made part of the incident. */
	List<IncidentCase> findByIncidentIdAndRemovedAtIsNullOrderByCreatedAtAscIdAsc(UUID incidentId);

	List<IncidentCase> findByIncidentIdInAndRemovedAtIsNull(Collection<UUID> incidentIds);

}
