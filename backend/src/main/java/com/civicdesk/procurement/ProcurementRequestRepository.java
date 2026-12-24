package com.civicdesk.procurement;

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
interface ProcurementRequestRepository
		extends JpaRepository<ProcurementRequest, UUID>, JpaSpecificationExecutor<ProcurementRequest> {

	/** The requests about the given asset that were handed in and not taken back since. */
	List<ProcurementRequest> findByAssetIdAndSubmittedAtIsNotNull(UUID assetId);

	List<ProcurementRequest> findByStatusInOrderByCreatedAtAscIdAsc(Collection<ProcurementStatus> statuses);

	long countByStatusIn(Collection<ProcurementStatus> statuses);

	long countByStatusInAndDepartmentId(Collection<ProcurementStatus> statuses, UUID departmentId);

}
