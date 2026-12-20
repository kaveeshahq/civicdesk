package com.civicdesk.incident;

import java.util.List;
import java.util.UUID;

import com.civicdesk.asset.AssetRecord;
import com.civicdesk.asset.AssetRecordSource;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the asset register is told about incidents: which incidents an asset was at fault in,
 * for its service history. The register does not know this module; it asks through the
 * question it defined itself.
 *
 * <p>The register shows an incident's number, title and stage to everyone who may see the
 * register, because a server that keeps failing is part of that server's story. The incident
 * itself stays with those who may see incidents.
 */
@Service
class IncidentAssetRecords implements AssetRecordSource {

	private final IncidentRepository incidents;

	IncidentAssetRecords(IncidentRepository incidents) {
		this.incidents = incidents;
	}

	@Override
	@Transactional(readOnly = true)
	public List<AssetRecord> recordsOf(UUID assetId) {
		return this.incidents.findByAssetId(assetId)
			.stream()
			.map((incident) -> new AssetRecord(AssetRecord.Kind.INCIDENT, incident.getId(),
					incident.getIncidentNumber(), incident.getTitle(), incident.getStatus().name(),
					incident.getStartedAt()))
			.toList();
	}

}
