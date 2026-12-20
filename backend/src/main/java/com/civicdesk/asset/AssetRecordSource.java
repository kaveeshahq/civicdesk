package com.civicdesk.asset;

import java.util.List;
import java.util.UUID;

/**
 * Answered by every module that keeps records naming assets, so an asset's service history
 * can tell its whole story without the register knowing those modules.
 */
public interface AssetRecordSource {

	/**
	 * The records that name the given asset, in any order. Called only for readers who may see
	 * the register, and inside a transaction.
	 */
	List<AssetRecord> recordsOf(UUID assetId);

}
