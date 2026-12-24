package com.civicdesk.procurement;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/**
 * An asset that came of a request: which line it was bought under, and who entered it in the
 * register. Written once and never changed; what becomes of the asset afterwards is the
 * register's business.
 */
@Entity
@Immutable
@Table(name = "procurement_asset")
class ProcurementAsset {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", updatable = false, nullable = false)
	private UUID id;

	@TenantId
	@Column(name = "institution_id", updatable = false, nullable = false)
	private UUID institutionId;

	@Column(name = "request_id", updatable = false, nullable = false)
	private UUID requestId;

	@Column(name = "item_id", updatable = false, nullable = false)
	private UUID itemId;

	@Column(name = "asset_id", updatable = false, nullable = false)
	private UUID assetId;

	@Column(name = "registered_by", updatable = false, nullable = false)
	private UUID registeredBy;

	@Column(name = "registered_at", updatable = false, nullable = false)
	private Instant registeredAt;

	protected ProcurementAsset() {
	}

	/** @param registeredBy the membership of whoever entered the asset in the register */
	static ProcurementAsset of(ProcurementItem item, UUID assetId, UUID registeredBy) {
		ProcurementAsset bought = new ProcurementAsset();
		bought.requestId = item.getRequestId();
		bought.itemId = item.getId();
		bought.assetId = assetId;
		bought.registeredBy = registeredBy;
		bought.registeredAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
		return bought;
	}

	UUID getId() {
		return this.id;
	}

	UUID getRequestId() {
		return this.requestId;
	}

	UUID getItemId() {
		return this.itemId;
	}

	UUID getAssetId() {
		return this.assetId;
	}

	UUID getRegisteredBy() {
		return this.registeredBy;
	}

	Instant getRegisteredAt() {
		return this.registeredAt;
	}

}
