package com.civicdesk.problem;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

/** Every query here is limited to the current institution automatically. */
@Transactional(readOnly = true)
interface ProblemActionRepository extends JpaRepository<ProblemAction, UUID> {

	/** The actions of a problem: those due soonest first. */
	List<ProblemAction> findByProblemIdOrderByDueOnAscCreatedAtAscIdAsc(UUID problemId);

	/** An action, if it belongs to the given problem. */
	Optional<ProblemAction> findByIdAndProblemId(UUID id, UUID problemId);

	long countByProblemIdAndStatus(UUID problemId, ProblemActionStatus status);

	List<ProblemAction> findByProblemIdAndStatus(UUID problemId, ProblemActionStatus status);

	List<ProblemAction> findByProblemIdInAndStatus(Collection<UUID> problemIds, ProblemActionStatus status);

	/** Every action at the given stage, across problems: those due soonest first. */
	List<ProblemAction> findByStatusOrderByDueOnAscCreatedAtAscIdAsc(ProblemActionStatus status);

}
