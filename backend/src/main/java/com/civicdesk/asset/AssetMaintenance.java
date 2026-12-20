package com.civicdesk.asset;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * One piece of work done on an asset: a repair, a service, an upgrade or an inspection.
 *
 * <p>A record is written once. One entered by mistake is withdrawn with a reason and stays on
 * record; the right one is entered again.
 */
@Entity
@Table(name = "asset_maintenance")
class AssetMaintenance extends InstitutionScopedEntity {

	@Column(name = "asset_id", updatable = false, nullable = false)
	private UUID assetId;

	@Column(name = "performed_on", updatable = false, nullable = false)
	private LocalDate performedOn;

	@Enumerated(EnumType.STRING)
	@Column(name = "kind", updatable = false, nullable = false, length = 20)
	private MaintenanceKind kind;

	@Column(name = "description", updatable = false, nullable = false, length = 2000)
	private String description;

	@Column(name = "performed_by", updatable = false, nullable = false, length = 200)
	private String performedBy;

	@Column(name = "cost", updatable = false, precision = 14, scale = 2)
	private BigDecimal cost;

	@Column(name = "case_id", updatable = false)
	private UUID caseId;

	@Column(name = "recorded_by", updatable = false, nullable = false)
	private UUID recordedBy;

	@Column(name = "withdrawn_reason", length = 500)
	private String withdrawnReason;

	@Column(name = "withdrawn_by")
	private UUID withdrawnBy;

	protected AssetMaintenance() {
	}

	/**
	 * Writes down a piece of work.
	 * @param performedOn the day it was done
	 * @param description what was done
	 * @param performedBy who did it, in words: a person, a unit or a company
	 * @param cost what it cost, in rupees; {@code null} if nothing or not known
	 * @param caseId the case it was done under, if any
	 * @param recordedBy the membership of whoever wrote it down
	 */
	static AssetMaintenance record(UUID assetId, LocalDate performedOn, MaintenanceKind kind, String description,
			String performedBy, BigDecimal cost, UUID caseId, UUID recordedBy) {
		String what = AssetDetails.tidy(description);
		String who = AssetDetails.tidy(performedBy);
		if (assetId == null || performedOn == null || kind == null || what == null || who == null
				|| recordedBy == null) {
			throw new IllegalArgumentException(
					"A maintenance record needs the asset, the day, the kind of work, what was done and by whom.");
		}
		if (cost != null && cost.signum() < 0) {
			throw new IllegalArgumentException("A cost cannot be less than nothing.");
		}
		AssetMaintenance record = new AssetMaintenance();
		record.assetId = assetId;
		record.performedOn = performedOn;
		record.kind = kind;
		record.description = what;
		record.performedBy = who;
		record.cost = (cost != null) ? cost.setScale(2, RoundingMode.UNNECESSARY) : null;
		record.caseId = caseId;
		record.recordedBy = recordedBy;
		return record;
	}

	/**
	 * Marks the record as entered by mistake. It stays on record with the reason.
	 * @param withdrawnBy the membership of whoever withdrew it
	 */
	void withdraw(String reason, UUID withdrawnBy) {
		if (isWithdrawn()) {
			throw new ConflictException("asset.maintenance-withdrawn",
					"This record was already withdrawn as entered by mistake.");
		}
		String why = AssetDetails.tidy(reason);
		if (why == null || withdrawnBy == null) {
			throw new IllegalArgumentException("Withdrawing a record needs a reason and who withdrew it.");
		}
		this.withdrawnReason = why;
		this.withdrawnBy = withdrawnBy;
	}

	boolean isWithdrawn() {
		return this.withdrawnReason != null;
	}

	/** The record in a few words: "Repair on 2026-12-01 by ABC Computers". */
	String described() {
		return this.kind.label() + " on " + this.performedOn + " by " + this.performedBy;
	}

	UUID getAssetId() {
		return this.assetId;
	}

	LocalDate getPerformedOn() {
		return this.performedOn;
	}

	MaintenanceKind getKind() {
		return this.kind;
	}

	String getDescription() {
		return this.description;
	}

	String getPerformedBy() {
		return this.performedBy;
	}

	BigDecimal getCost() {
		return this.cost;
	}

	UUID getCaseId() {
		return this.caseId;
	}

	UUID getRecordedBy() {
		return this.recordedBy;
	}

	String getWithdrawnReason() {
		return this.withdrawnReason;
	}

	UUID getWithdrawnBy() {
		return this.withdrawnBy;
	}

}
