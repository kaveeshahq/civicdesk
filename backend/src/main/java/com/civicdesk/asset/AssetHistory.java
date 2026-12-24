package com.civicdesk.asset;

import java.util.UUID;

import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import com.civicdesk.shared.audit.AuditTrail;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/**
 * The history of an asset: what is shown on the record itself as its timeline. Whatever is
 * added to it is written to the institution's audit log too, in the same transaction, so the
 * two cannot tell different stories.
 */
@Component
class AssetHistory {

	private final AssetActivityRepository activities;

	private final AssetRepository records;

	private final AuditTrail audit;

	AssetHistory(AssetActivityRepository activities, AssetRepository records, AuditTrail audit) {
		this.activities = activities;
		this.records = records;
		this.audit = audit;
	}

	/** Adds to the history, and writes the same to the audit log. */
	AssetActivity save(AssetActivity activity) {
		AssetActivity saved = this.activities.save(activity);
		Asset record = this.records.findById(activity.getAssetId()).orElseThrow();
		this.audit.record(AuditEntry.of(AuditArea.ASSET, activity.getType(), record.getId(),
				record.getAssetNumber(), detail(activity), activity.getActor()));
		return saved;
	}

	Page<AssetActivity> findByAssetId(UUID assetId, Pageable pageable) {
		return this.activities.findByAssetId(assetId, pageable);
	}

	/** What the line adds to the name of the action: the note, where there is one. */
	private static String detail(AssetActivity activity) {
		return activity.getNote();
	}
}
