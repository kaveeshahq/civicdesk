package com.civicdesk.asset;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * One piece of IT equipment in the institution's register. All rules about what an entry must
 * say, and when it may change, live in this class.
 *
 * <p>The location it is kept at and the member who registered it are referred to by id, so an
 * asset can only point at things of its own institution.
 */
@Entity
@Table(name = "asset")
class Asset extends InstitutionScopedEntity {

	@Column(name = "asset_number", updatable = false, nullable = false, length = 20)
	private String assetNumber;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private AssetStatus status;

	@Enumerated(EnumType.STRING)
	@Column(name = "category", nullable = false, length = 30)
	private AssetCategory category;

	@Column(name = "description", nullable = false, length = 300)
	private String description;

	@Column(name = "inventory_number", length = 100)
	private String inventoryNumber;

	@Column(name = "serial_number", length = 100)
	private String serialNumber;

	@Enumerated(EnumType.STRING)
	@Column(name = "physical_condition", nullable = false, length = 20)
	private AssetCondition condition;

	@Column(name = "location_id", nullable = false)
	private UUID locationId;

	@Column(name = "purchased_on")
	private LocalDate purchasedOn;

	@Column(name = "supplier", length = 200)
	private String supplier;

	@Column(name = "purchase_cost", precision = 14, scale = 2)
	private BigDecimal purchaseCost;

	@Column(name = "purchase_reference", length = 100)
	private String purchaseReference;

	@Column(name = "warranty_until")
	private LocalDate warrantyUntil;

	@Column(name = "notes", length = 2000)
	private String notes;

	@Column(name = "withdrawn_reason", length = 500)
	private String withdrawnReason;

	@Column(name = "registered_by", updatable = false, nullable = false)
	private UUID registeredBy;

	protected Asset() {
	}

	/**
	 * Enters a piece of equipment in the register.
	 * @param status what it is being used for at the moment; nothing is registered as withdrawn
	 * @param locationId where it is kept
	 * @param registeredBy the membership of whoever entered it
	 * @param today the current date where the institution is
	 */
	static Asset register(String assetNumber, AssetDetails details, AssetStatus status, AssetCondition condition,
			UUID locationId, UUID registeredBy, LocalDate today) {
		check(details, today);
		if (status == null || condition == null || locationId == null) {
			throw new IllegalArgumentException("An asset needs a status, a condition and the location it is kept at.");
		}
		if (!status.canBeRegisteredAs()) {
			throw new InvalidRequestException("asset.status-invalid",
					"An asset is registered as in use, in store or under repair. An entry made by mistake is"
							+ " withdrawn afterwards.");
		}
		Asset asset = new Asset();
		asset.assetNumber = assetNumber;
		asset.status = status;
		asset.condition = condition;
		asset.locationId = locationId;
		asset.registeredBy = registeredBy;
		asset.apply(details);
		return asset;
	}

	/**
	 * Corrects what the entry says about the piece of equipment.
	 * @param today the current date where the institution is
	 * @return what changed, one line per detail, in words fit for the asset's history; empty
	 * if the new details are the same as the old
	 */
	List<String> changeDetails(AssetDetails details, LocalDate today) {
		requireOpen();
		check(details, today);
		List<String> changes = new ArrayList<>();
		describe(changes, "Category", this.category.label(), details.category().label());
		describe(changes, "Description", this.description, details.description());
		describe(changes, "Inventory number", this.inventoryNumber, details.inventoryNumber());
		describe(changes, "Serial number", this.serialNumber, details.serialNumber());
		describe(changes, "Purchased on", this.purchasedOn, details.purchasedOn());
		describe(changes, "Supplier", this.supplier, details.supplier());
		describe(changes, "Purchase cost", this.purchaseCost, details.purchaseCost());
		describe(changes, "Purchase reference", this.purchaseReference, details.purchaseReference());
		describe(changes, "Warranty until", this.warrantyUntil, details.warrantyUntil());
		if (!Objects.equals(this.notes, details.notes())) {
			// Too long to quote twice; the entry itself shows the new ones.
			changes.add("Notes changed");
		}
		apply(details);
		return changes;
	}

	/**
	 * Marks the entry as made by mistake. It stays on record with the reason, gives up its
	 * inventory number for the right entry to carry, and can no longer change.
	 */
	void withdraw(String reason) {
		requireOpen();
		String tidied = AssetDetails.tidy(reason);
		if (tidied == null) {
			throw new IllegalArgumentException("Withdrawing an asset needs a reason.");
		}
		this.status = AssetStatus.WITHDRAWN;
		this.withdrawnReason = tidied;
	}

	/** Nothing more can be done to an entry that was made by mistake. */
	void requireOpen() {
		if (this.status == AssetStatus.WITHDRAWN) {
			throw new ConflictException("asset.withdrawn",
					"This entry was withdrawn as made by mistake. It can no longer be changed.");
		}
	}

	/** Whether the asset is still under warranty on the given day. */
	WarrantyState warrantyState(LocalDate today) {
		return WarrantyState.on(this.warrantyUntil, today);
	}

	/** The asset in a few words: {@code AST-0042: Dell OptiPlex 3080 (BOR/INV/2021/0456)}. */
	String described() {
		return this.assetNumber + ": " + this.description
				+ ((this.inventoryNumber != null) ? " (" + this.inventoryNumber + ")" : "");
	}

	/** What every entry must say, and which dates make sense. */
	private static void check(AssetDetails details, LocalDate today) {
		if (details.category() == null || details.description() == null) {
			throw new IllegalArgumentException("An asset needs a category and a description.");
		}
		if (details.purchaseCost() != null && details.purchaseCost().signum() < 0) {
			throw new IllegalArgumentException("A cost cannot be less than nothing.");
		}
		if (details.purchasedOn() != null && details.purchasedOn().isAfter(today)) {
			throw new InvalidRequestException("asset.date-in-future",
					"An asset cannot have been bought in the future. Register it once it has arrived.");
		}
		if (details.purchasedOn() != null && details.warrantyUntil() != null
				&& details.warrantyUntil().isBefore(details.purchasedOn())) {
			throw new InvalidRequestException("asset.warranty-before-purchase",
					"The warranty is said to end on " + details.warrantyUntil() + ", before the asset was bought on "
							+ details.purchasedOn() + ". Correct whichever is wrong.");
		}
	}

	private static void describe(List<String> changes, String label, Object before, Object after) {
		if (!Objects.equals(before, after)) {
			changes.add(label + ": " + shown(before) + " → " + shown(after));
		}
	}

	private static String shown(Object value) {
		return (value != null) ? value.toString() : "(none)";
	}

	private void apply(AssetDetails details) {
		this.category = details.category();
		this.description = details.description();
		this.inventoryNumber = details.inventoryNumber();
		this.serialNumber = details.serialNumber();
		this.purchasedOn = details.purchasedOn();
		this.supplier = details.supplier();
		this.purchaseCost = details.purchaseCost();
		this.purchaseReference = details.purchaseReference();
		this.warrantyUntil = details.warrantyUntil();
		this.notes = details.notes();
	}

	String getAssetNumber() {
		return this.assetNumber;
	}

	AssetStatus getStatus() {
		return this.status;
	}

	AssetCategory getCategory() {
		return this.category;
	}

	String getDescription() {
		return this.description;
	}

	String getInventoryNumber() {
		return this.inventoryNumber;
	}

	String getSerialNumber() {
		return this.serialNumber;
	}

	AssetCondition getCondition() {
		return this.condition;
	}

	UUID getLocationId() {
		return this.locationId;
	}

	LocalDate getPurchasedOn() {
		return this.purchasedOn;
	}

	String getSupplier() {
		return this.supplier;
	}

	BigDecimal getPurchaseCost() {
		return this.purchaseCost;
	}

	String getPurchaseReference() {
		return this.purchaseReference;
	}

	LocalDate getWarrantyUntil() {
		return this.warrantyUntil;
	}

	String getNotes() {
		return this.notes;
	}

	String getWithdrawnReason() {
		return this.withdrawnReason;
	}

	UUID getRegisteredBy() {
		return this.registeredBy;
	}

}
