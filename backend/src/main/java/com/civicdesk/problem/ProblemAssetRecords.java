package com.civicdesk.problem;

import java.util.List;
import java.util.UUID;

import com.civicdesk.asset.AssetRecord;
import com.civicdesk.asset.AssetRecordSource;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tells the asset register which problems are about an asset, for its service history. The
 * register asks; it does not know problems.
 */
@Service
class ProblemAssetRecords implements AssetRecordSource {

	private final ProblemRepository problems;

	ProblemAssetRecords(ProblemRepository problems) {
		this.problems = problems;
	}

	@Override
	@Transactional(readOnly = true)
	public List<AssetRecord> recordsOf(UUID assetId) {
		return this.problems.findByAssetId(assetId)
			.stream()
			.map((problem) -> new AssetRecord(AssetRecord.Kind.PROBLEM, problem.getId(), problem.getProblemNumber(),
					problem.getTitle(), problem.getStatus().name(), problem.getCreatedAt()))
			.toList();
	}

}
