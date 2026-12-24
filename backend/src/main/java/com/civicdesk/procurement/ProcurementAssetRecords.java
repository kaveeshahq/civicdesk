package com.civicdesk.procurement;

import java.util.List;
import java.util.UUID;

import com.civicdesk.asset.AssetRecord;
import com.civicdesk.asset.AssetRecordSource;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tells the asset register which procurement requests are about an asset, for its service
 * history. The register asks; it does not know procurement.
 *
 * <p>A draft is left out: nothing has been asked for yet. A request counts from the moment it
 * is handed in, and one cancelled after that stays listed as cancelled.
 */
@Service
class ProcurementAssetRecords implements AssetRecordSource {

	private final ProcurementRequestRepository requests;

	ProcurementAssetRecords(ProcurementRequestRepository requests) {
		this.requests = requests;
	}

	@Override
	@Transactional(readOnly = true)
	public List<AssetRecord> recordsOf(UUID assetId) {
		return this.requests.findByAssetIdAndSubmittedAtIsNotNull(assetId)
			.stream()
			.map((request) -> new AssetRecord(AssetRecord.Kind.PROCUREMENT, request.getId(),
					request.getRequestNumber(), request.getTitle(), request.getStatus().name(),
					request.getSubmittedAt()))
			.toList();
	}

}
