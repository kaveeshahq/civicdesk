package com.civicdesk.procurement;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

/** Every query here is limited to the current institution automatically. */
@Transactional(readOnly = true)
interface ProcurementAssetRepository extends JpaRepository<ProcurementAsset, UUID> {

	/** The assets that came of these requests, each request's in the order they were entered. */
	List<ProcurementAsset> findByRequestIdInOrderByRegisteredAtAscIdAsc(Collection<UUID> requestIds);

	long countByItemId(UUID itemId);

	/** The request an asset was bought under, if it was bought under one. */
	Optional<ProcurementAsset> findByAssetId(UUID assetId);

}
