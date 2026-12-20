package com.civicdesk.transfer;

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
interface EquipmentTransferRepository
		extends JpaRepository<EquipmentTransfer, UUID>, JpaSpecificationExecutor<EquipmentTransfer> {

	/** The transfers that belong to a case, in the order they were asked for. */
	List<EquipmentTransfer> findByCaseIdOrderByCreatedAtAscIdAsc(UUID caseId);

}
