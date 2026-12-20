package com.civicdesk.servicedesk;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.civicdesk.asset.AssetCase;
import com.civicdesk.asset.AssetCases;
import com.civicdesk.asset.AssetRecord;
import com.civicdesk.asset.AssetRecordSource;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the asset register is told about cases: which cases name an asset, for its service
 * history, and which case a piece of work was done under. The register does not know this
 * module; it asks through the questions it defined itself.
 *
 * <p>The register shows a case's number, title and stage to everyone who may see the
 * register, because that is part of the story of the asset. The case itself, with its
 * description, comments and timeline, stays with those who may see the case.
 */
@Service
class CaseAssetRecords implements AssetCases, AssetRecordSource {

	private final ServiceCaseRepository cases;

	CaseAssetRecords(ServiceCaseRepository cases) {
		this.cases = cases;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<AssetCase> findVisibleTo(UUID caseId, InstitutionAccess access) {
		return this.cases.findById(caseId)
			.filter((serviceCase) -> CaseVisibility.canSee(access, serviceCase))
			.map(CaseAssetRecords::toAssetCase);
	}

	@Override
	@Transactional(readOnly = true)
	public Map<UUID, AssetCase> findByIds(Collection<UUID> caseIds) {
		if (caseIds.isEmpty()) {
			return Map.of();
		}
		return this.cases.findAllById(caseIds)
			.stream()
			.map(CaseAssetRecords::toAssetCase)
			.collect(Collectors.toMap(AssetCase::id, Function.identity()));
	}

	@Override
	@Transactional(readOnly = true)
	public List<AssetRecord> recordsOf(UUID assetId) {
		return this.cases.findByAssetId(assetId)
			.stream()
			.map((serviceCase) -> new AssetRecord(AssetRecord.Kind.CASE, serviceCase.getId(),
					serviceCase.getCaseNumber(), serviceCase.getTitle(), serviceCase.getStatus().name(),
					serviceCase.getCreatedAt()))
			.toList();
	}

	private static AssetCase toAssetCase(ServiceCase serviceCase) {
		return new AssetCase(serviceCase.getId(), serviceCase.getCaseNumber(), serviceCase.getTitle());
	}

}
