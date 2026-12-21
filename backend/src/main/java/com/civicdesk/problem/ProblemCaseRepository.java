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
interface ProblemCaseRepository extends JpaRepository<ProblemCase, UUID> {

	Optional<ProblemCase> findByProblemIdAndCaseIdAndRemovedAtIsNull(UUID problemId, UUID caseId);

	/** In the order the cases were linked. */
	List<ProblemCase> findByProblemIdAndRemovedAtIsNullOrderByCreatedAtAscIdAsc(UUID problemId);

	List<ProblemCase> findByProblemIdInAndRemovedAtIsNull(Collection<UUID> problemIds);

	/** The links of any problem to the given cases. */
	List<ProblemCase> findByCaseIdInAndRemovedAtIsNull(Collection<UUID> caseIds);

}
