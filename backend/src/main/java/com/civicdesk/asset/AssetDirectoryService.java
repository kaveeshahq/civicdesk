package com.civicdesk.asset;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Answers other modules' questions about assets, and takes their reports of assets moving.
 * This is the only way into the register from outside the module.
 */
@Service
class AssetDirectoryService implements AssetDirectory, AssetJourneys {

	private final AssetRepository assets;

	private final AssetAssignmentRepository assignments;

	private final AssetActivityRepository activities;

	AssetDirectoryService(AssetRepository assets, AssetAssignmentRepository assignments,
			AssetActivityRepository activities) {
		this.assets = assets;
		this.assignments = assignments;
		this.activities = activities;
	}

	@Override
	@Transactional(readOnly = true)
	public AssetRef requireUsable(UUID assetId, InstitutionAccess access) {
		Asset asset = this.assets.findById(assetId)
			.filter((found) -> mayName(found, access))
			.orElseThrow(() -> new NotFoundException("asset.not-found", "No asset has the id " + assetId + "."));
		asset.requireOpen();
		return toRef(asset);
	}

	@Override
	@Transactional(readOnly = true)
	public Map<UUID, AssetRef> findByIds(Collection<UUID> assetIds) {
		if (assetIds.isEmpty()) {
			return Map.of();
		}
		return this.assets.findAllById(assetIds)
			.stream()
			.map(AssetDirectoryService::toRef)
			.collect(Collectors.toMap(AssetRef::id, Function.identity()));
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void dispatched(UUID assetId, AssetJourney journey, InstitutionAccess access) {
		Asset asset = this.assets.findById(assetId).orElse(null);
		if (asset != null && asset.leftFor(journey.to(), journey.reference())) {
			this.assets.saveAndFlush(asset);
			record(asset, AssetActivityType.DISPATCHED, access,
					"Left " + journey.from() + " for " + journey.to() + " with " + journey.reference());
		}
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void received(UUID assetId, AssetJourney journey, InstitutionAccess access) {
		Asset asset = this.assets.findById(assetId).orElse(null);
		if (asset == null) {
			return;
		}
		boolean noted = (journey.toLocationId() != null) ? asset.arrivedAt(journey.toLocationId())
				: asset.arrivedOutside(journey.to(), journey.reference());
		if (noted) {
			this.assets.saveAndFlush(asset);
			record(asset, AssetActivityType.RECEIVED, access,
					"Arrived at " + journey.to() + " from " + journey.from() + " with " + journey.reference());
		}
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void withdrawn(UUID assetId, String reference, InstitutionAccess access) {
		Asset asset = this.assets.findById(assetId).orElse(null);
		if (asset != null && asset.journeyWithdrawn(reference)) {
			this.assets.saveAndFlush(asset);
			record(asset, AssetActivityType.TRANSFER_WITHDRAWN, access, reference
					+ " was entered by mistake. Where this asset is kept was left as it stands; check that it is right.");
		}
	}

	/**
	 * Those who see the register may name any asset. Everyone else may name what they hold
	 * themselves, and a Department Manager what was given out to their own department.
	 */
	private boolean mayName(Asset asset, InstitutionAccess access) {
		if (access.may(Authorities.INSTITUTION_ASSET_VIEW)) {
			return true;
		}
		return this.assignments.findByAssetIdAndEndedOnIsNull(asset.getId())
			.filter((held) -> access.membershipId().equals(held.getHolderMembershipId())
					|| (access.may(Authorities.INSTITUTION_ASSET_VIEW_DEPARTMENT) && access.departmentId() != null
							&& access.departmentId().equals(held.getDepartmentId())))
			.isPresent();
	}

	private void record(Asset asset, AssetActivityType type, InstitutionAccess access, String note) {
		this.activities.save(AssetActivity.of(asset.getId(), type, access.membershipId(), note));
	}

	private static AssetRef toRef(Asset asset) {
		return new AssetRef(asset.getId(), asset.getAssetNumber(), asset.getDescription(),
				(asset.getInventoryNumber() != null) ? asset.getInventoryNumber() : asset.getSerialNumber(),
				asset.getStatus().isOpen());
	}

}
