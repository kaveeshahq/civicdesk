package com.civicdesk.problem;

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
interface ProblemIncidentRepository extends JpaRepository<ProblemIncident, UUID> {

	Optional<ProblemIncident> findByProblemIdAndIncidentIdAndRemovedAtIsNull(UUID problemId, UUID incidentId);

	/** In the order the incidents were linked. */
	List<ProblemIncident> findByProblemIdAndRemovedAtIsNullOrderByCreatedAtAscIdAsc(UUID problemId);

	List<ProblemIncident> findByProblemIdInAndRemovedAtIsNull(Collection<UUID> problemIds);

	/** The links of any problem to the given incidents. */
	List<ProblemIncident> findByIncidentIdInAndRemovedAtIsNull(Collection<UUID> incidentIds);

}
