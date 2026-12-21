package com.civicdesk.problem;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every query here is limited to the current institution automatically. The repository is
 * transactional as a whole because institution-owned data can only be read inside a
 * transaction (see {@link com.civicdesk.shared.tenancy.InstitutionScopedEntity}).
 */
@Transactional(readOnly = true)
interface ProblemRepository extends JpaRepository<Problem, UUID>, JpaSpecificationExecutor<Problem> {

	/** The known issues at the given stages, in the order they were written down. */
	List<Problem> findByKnownIssueTrueAndStatusInOrderByCreatedAtAscIdAsc(Collection<ProblemStatus> statuses);

	/** The problems about the given asset. */
	List<Problem> findByAssetId(UUID assetId);

	/** The problems about any of the given assets that are not at the given stage. */
	List<Problem> findByAssetIdInAndStatusNot(Collection<UUID> assetIds, ProblemStatus status);

}
