package com.civicdesk.incident;

import java.time.Instant;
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
interface IncidentRepository extends JpaRepository<Incident, UUID>, JpaSpecificationExecutor<Incident> {

	List<Incident> findByStatusIn(Collection<IncidentStatus> statuses);

	long countByStatusIn(Collection<IncidentStatus> statuses);

	long countByStatusInAndMajorTrue(Collection<IncidentStatus> statuses);

	/** The incidents that began at or after the given moment and are not at the given stage. */
	List<Incident> findByStartedAtGreaterThanEqualAndStatusNotOrderByStartedAtAscIdAsc(Instant since,
			IncidentStatus status);

	/** The incidents the given asset was at fault in. */
	List<Incident> findByAssetId(UUID assetId);

}
