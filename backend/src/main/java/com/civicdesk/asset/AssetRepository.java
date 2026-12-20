package com.civicdesk.asset;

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
interface AssetRepository extends JpaRepository<Asset, UUID>, JpaSpecificationExecutor<Asset> {

	/**
	 * The asset that carries the given inventory number, however it is typed, leaving out
	 * entries at the given status. There is at most one that was not withdrawn.
	 */
	Optional<Asset> findByInventoryNumberIgnoreCaseAndStatusNot(String inventoryNumber, AssetStatus status);

}
