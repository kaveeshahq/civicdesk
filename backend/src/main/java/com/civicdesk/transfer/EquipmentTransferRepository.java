package com.civicdesk.transfer;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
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

	long countByStatus(TransferStatus status);

	/** The transfers that move the given asset. */
	List<EquipmentTransfer> findByAssetId(UUID assetId);

	/** The transfers at the given stage whose item left on or before the given day. */
	List<EquipmentTransfer> findByStatusAndDispatchedOnLessThanEqualOrderByDispatchedOnAscIdAsc(TransferStatus status,
			LocalDate dispatchedOn);

	/** The transfers that belong to a case, in the order they were asked for. */
	List<EquipmentTransfer> findByCaseIdOrderByCreatedAtAscIdAsc(UUID caseId);

	/**
	 * The transfer that takes the item of the given transfer back, leaving out returns at the
	 * given stages. There is at most one that was neither cancelled nor withdrawn.
	 */
	Optional<EquipmentTransfer> findByReturnOfAndStatusNotIn(UUID returnOf, Collection<TransferStatus> statuses);

	/** The same for several transfers at once. */
	List<EquipmentTransfer> findByReturnOfInAndStatusNotIn(Collection<UUID> returnOf,
			Collection<TransferStatus> statuses);

}
