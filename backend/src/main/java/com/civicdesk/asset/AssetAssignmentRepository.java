package com.civicdesk.asset;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

/** Every query here is limited to the current institution automatically. */
@Transactional(readOnly = true)
interface AssetAssignmentRepository extends JpaRepository<AssetAssignment, UUID> {

	/** Who holds the asset now, if anyone does. */
	Optional<AssetAssignment> findByAssetIdAndEndedOnIsNull(UUID assetId);

	/** The same for several assets at once. */
	List<AssetAssignment> findByAssetIdInAndEndedOnIsNull(Collection<UUID> assetIds);

	/** Everyone who has held the asset, the latest first. */
	List<AssetAssignment> findByAssetIdOrderByAssignedOnDescCreatedAtDesc(UUID assetId);

	/** What the member holds now. */
	List<AssetAssignment> findByHolderMembershipIdAndEndedOnIsNull(UUID holderMembershipId);

	/** What the department has now. */
	Page<AssetAssignment> findByDepartmentIdAndEndedOnIsNull(UUID departmentId, Pageable pageable);

}
