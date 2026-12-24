package com.civicdesk.procurement;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.civicdesk.asset.AssetRecord;
import com.civicdesk.asset.AssetRecordSource;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tells the asset register which procurement requests concern an asset, for its service
 * history: the requests to repair or replace it, and the request it was bought under. The
 * register asks; it does not know procurement.
 *
 * <p>A draft is left out: nothing has been asked for yet. A request counts from the moment it
 * is handed in, and one cancelled after that stays listed as cancelled.
 */
@Service
class ProcurementAssetRecords implements AssetRecordSource {

	private final ProcurementRequestRepository requests;

	private final ProcurementAssetRepository boughtAssets;

	ProcurementAssetRecords(ProcurementRequestRepository requests, ProcurementAssetRepository boughtAssets) {
		this.requests = requests;
		this.boughtAssets = boughtAssets;
	}

	@Override
	@Transactional(readOnly = true)
	public List<AssetRecord> recordsOf(UUID assetId) {
		List<AssetRecord> records = new ArrayList<>();
		this.boughtAssets.findByAssetId(assetId)
			.flatMap((bought) -> this.requests.findById(bought.getRequestId()))
			.ifPresent((request) -> records.add(record(request, "Bought under this request: " + request.getTitle())));
		this.requests.findByAssetIdAndSubmittedAtIsNotNull(assetId)
			.forEach((request) -> records.add(record(request, request.getTitle())));
		return records;
	}

	private static AssetRecord record(ProcurementRequest request, String summary) {
		return new AssetRecord(AssetRecord.Kind.PROCUREMENT, request.getId(), request.getRequestNumber(), summary,
				request.getStatus().name(), request.getSubmittedAt());
	}

}
