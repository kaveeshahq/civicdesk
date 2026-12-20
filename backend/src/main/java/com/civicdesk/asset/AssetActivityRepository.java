package com.civicdesk.asset;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

/** Every query here is limited to the current institution automatically. */
@Transactional(readOnly = true)
interface AssetActivityRepository extends JpaRepository<AssetActivity, UUID> {

	Page<AssetActivity> findByAssetId(UUID assetId, Pageable pageable);

}
