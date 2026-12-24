package com.civicdesk.servicedesk;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every query here is limited to the current institution automatically. The repository is
 * transactional as a whole because institution-owned data can only be read inside a
 * transaction (see {@link com.civicdesk.shared.tenancy.InstitutionScopedEntity}).
 */
@Transactional(readOnly = true)
interface ServiceCaseRepository extends JpaRepository<ServiceCase, UUID>, JpaSpecificationExecutor<ServiceCase> {

	/** The cases that name the given asset. */
	List<ServiceCase> findByAssetId(UUID assetId);

	/** The cases not at one of the given stages on which nothing has happened since the given moment. */
	@Query("""
			select serviceCase from ServiceCase serviceCase
			 where serviceCase.status not in :finished
			   and not exists (select 1 from CaseActivity activity
			                    where activity.caseId = serviceCase.id and activity.occurredAt > :since)
			 order by serviceCase.createdAt, serviceCase.id
			""")
	List<ServiceCase> findQuietSince(Collection<CaseStatus> finished, Instant since);

	/** The cases reported at or after the given moment that name an asset and are not at the given stage. */
	List<ServiceCase> findByAssetIdIsNotNullAndCreatedAtGreaterThanEqualAndStatusNotOrderByCreatedAtAscIdAsc(
			Instant since, CaseStatus status);

}
