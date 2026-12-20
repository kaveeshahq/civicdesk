package com.civicdesk.transfer;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import com.civicdesk.asset.AssetRecord;
import com.civicdesk.asset.AssetRecordSource;
import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.organization.UnitRef;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the asset register is told about transfers: which transfers moved an asset, for its
 * service history. The register does not know this module; it asks through the question it
 * defined itself.
 *
 * <p>The register shows a transfer's number, its route, its stage and the days the item left
 * and arrived to everyone who may see the register, because where an asset has been is part
 * of its story. The transfer itself stays with those who may see transfers.
 */
@Service
class TransferAssetRecords implements AssetRecordSource {

	private final EquipmentTransferRepository transfers;

	private final OrganizationDirectory organization;

	TransferAssetRecords(EquipmentTransferRepository transfers, OrganizationDirectory organization) {
		this.transfers = transfers;
		this.organization = organization;
	}

	@Override
	@Transactional(readOnly = true)
	public List<AssetRecord> recordsOf(UUID assetId) {
		List<EquipmentTransfer> found = this.transfers.findByAssetId(assetId);
		Map<UUID, UnitRef> locations = this.organization.findLocations(found.stream()
			.flatMap((transfer) -> Stream.of(transfer.getFrom().locationId(), transfer.getTo().locationId()))
			.filter(Objects::nonNull)
			.distinct()
			.toList());
		return found.stream()
			.map((transfer) -> new AssetRecord(AssetRecord.Kind.TRANSFER, transfer.getId(),
					transfer.getTransferNumber(), summaryOf(transfer, locations), transfer.getStatus().name(),
					transfer.getCreatedAt()))
			.toList();
	}

	/** "From Polonnaruwa to Head Office. Left on 2026-12-01, arrived on 2026-12-03." */
	private static String summaryOf(EquipmentTransfer transfer, Map<UUID, UnitRef> locations) {
		String route = "From " + nameOf(transfer.getFrom(), locations) + " to " + nameOf(transfer.getTo(), locations)
				+ (transfer.isReturn() ? " (the way back)" : "") + ".";
		if (transfer.getDispatch() == null) {
			return route + " Has not left.";
		}
		return route + " Left on " + transfer.getDispatch().dispatchedOn()
				+ ((transfer.getReceipt() != null) ? ", arrived on " + transfer.getReceipt().receivedOn() + "."
						: ", has not arrived.");
	}

	private static String nameOf(TransferPlace place, Map<UUID, UnitRef> locations) {
		return place.isOutside() ? place.outsidePlace() : locations.get(place.locationId()).name();
	}

}
