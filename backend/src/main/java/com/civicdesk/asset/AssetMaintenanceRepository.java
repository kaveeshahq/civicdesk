package com.civicdesk.asset;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every query here is limited to the current institution automatically. The repository is
 * transactional as a whole because institution-owned data can only be read inside a
 * transaction (see {@link com.civicdesk.shared.tenancy.InstitutionScopedEntity}).
 */
@Transactional(readOnly = true)
interface AssetMaintenanceRepository extends JpaRepository<AssetMaintenance, UUID> {

	/** The work written down for an asset, including records that were withdrawn. */
	Page<AssetMaintenance> findByAssetId(UUID assetId, Pageable pageable);

	/** A record, provided it belongs to the given asset. */
	Optional<AssetMaintenance> findByIdAndAssetId(UUID id, UUID assetId);

	/** The work that counts: everything written down for an asset and not withdrawn. */
	List<AssetMaintenance> findByAssetIdAndWithdrawnReasonIsNull(UUID assetId);

}
