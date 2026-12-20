package com.civicdesk.asset;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/**
 * One thing that happened to an asset's entry: who did it, when, and what changed. Together
 * these are the asset's history. They are written once and never altered.
 */
@Entity
@Immutable
@Table(name = "asset_activity")
class AssetActivity {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", updatable = false, nullable = false)
	private UUID id;

	@TenantId
	@Column(name = "institution_id", updatable = false, nullable = false)
	private UUID institutionId;

	@Column(name = "asset_id", updatable = false, nullable = false)
	private UUID assetId;

	@Enumerated(EnumType.STRING)
	@Column(name = "activity_type", updatable = false, nullable = false, length = 30)
	private AssetActivityType type;

	@Column(name = "actor", updatable = false, nullable = false)
	private UUID actor;

	@Column(name = "occurred_at", updatable = false, nullable = false)
	private Instant occurredAt;

	@Column(name = "note", updatable = false, length = 4000)
	private String note;

	protected AssetActivity() {
	}

	/**
	 * @param actor the membership of whoever did it
	 * @param note what there is to say about it, such as what changed; may be absent when the
	 * kind of entry says it all
	 */
	static AssetActivity of(UUID assetId, AssetActivityType type, UUID actor, String note) {
		AssetActivity activity = new AssetActivity();
		activity.assetId = assetId;
		activity.type = type;
		activity.actor = actor;
		activity.occurredAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
		activity.note = note;
		return activity;
	}

	UUID getId() {
		return this.id;
	}

	UUID getAssetId() {
		return this.assetId;
	}

	AssetActivityType getType() {
		return this.type;
	}

	UUID getActor() {
		return this.actor;
	}

	Instant getOccurredAt() {
		return this.occurredAt;
	}

	String getNote() {
		return this.note;
	}

}
