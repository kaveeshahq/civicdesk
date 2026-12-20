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

	@Column(name = "disposed_on")
	private LocalDate disposedOn;

	@Enumerated(EnumType.STRING)
	@Column(name = "disposal_method", length = 30)
	private DisposalMethod disposalMethod;

	@Column(name = "disposal_reason", length = 500)
	private String disposalReason;

	@Column(name = "disposal_reference", length = 100)
	private String disposalReference;

	@Enumerated(EnumType.STRING)
	@Column(name = "away_state", length = 20)
	private AssetAway.State awayState;

	@Column(name = "away_place", length = 200)
	private String awayPlace;

	@Column(name = "away_reference", length = 50)
	private String awayReference;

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
		if (!status.isOpen()) {
			throw new InvalidRequestException("asset.status-invalid",
					"An asset is registered as in use, in store or under repair. Disposing of an asset and"
							+ " withdrawing an entry are done afterwards, with their own requests.");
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
		clearAway();
		this.withdrawnReason = tidied;
	}

	/**
	 * Says what the asset is being used for now.
	 * @param held whether someone holds the asset at the moment
	 * @return the change in words fit for the asset's history, or {@code null} if it already
	 * was what it is said to be
	 */
	String changeStatus(AssetStatus to, boolean held) {
		requireOpen();
		if (to == null) {
			throw new IllegalArgumentException("A status is needed.");
		}
		if (!to.isOpen()) {
			throw new InvalidRequestException("asset.status-invalid",
					"An asset can be said to be in use, in store or under repair. Disposing of an asset and"
							+ " withdrawing an entry have their own requests.");
		}
		if (to == AssetStatus.IN_STORE && held) {
			throw new ConflictException("asset.assigned",
					"This asset is held by someone, so it is not in store. Take it back from them first.");
		}
		if (to == this.status) {
			return null;
		}
		String change = this.status.label() + " → " + to.label();
		this.status = to;
		return change;
	}

	/**
	 * Says what state the asset was found in.
	 * @return the change in words fit for the asset's history, or {@code null} if nothing changed
	 */
	String changeCondition(AssetCondition to) {
		requireOpen();
		if (to == null) {
			throw new IllegalArgumentException("A condition is needed.");
		}
		if (to == this.condition) {
			return null;
		}
		String change = this.condition.label() + " → " + to.label();
		this.condition = to;
		return change;
	}

	/**
	 * Says where the asset is kept now, by the word of whoever keeps the register. That word
	 * is final: an asset that was shown as on its way or at an outside place no longer is.
	 * @return whether this changed anything
	 */
	boolean moveTo(UUID locationId) {
		requireOpen();
		if (locationId == null) {
			throw new IllegalArgumentException("A location is needed.");
		}
		if (locationId.equals(this.locationId) && this.awayState == null) {
			return false;
		}
		this.locationId = locationId;
		clearAway();
		return true;
	}

	/**
	 * The asset has left for somewhere. Until it is said to have arrived it is on its way.
	 * @param place where it is going, in words
	 * @param reference the record that says so
	 * @return whether this was noted; a closed entry is left alone
	 */
	boolean leftFor(String place, String reference) {
		if (!this.status.isOpen()) {
			return false;
		}
		away(AssetAway.State.IN_TRANSIT, place, reference);
		return true;
	}

	/**
	 * The asset has arrived at one of the institution's locations, which is where it is kept
	 * from now on.
	 * @return whether this was noted; a closed entry is left alone
	 */
	boolean arrivedAt(UUID locationId) {
		if (locationId == null) {
			throw new IllegalArgumentException("A location is needed.");
		}
		if (!this.status.isOpen()) {
			return false;
		}
		this.locationId = locationId;
		clearAway();
		return true;
	}

	/**
	 * The asset has arrived at a place that is not the institution's. The location it is kept
	 * at stays what it was: that is where it belongs when it comes back.
	 * @param place the outside place, in words
	 * @param reference the record that says so
	 * @return whether this was noted; a closed entry is left alone
	 */
	boolean arrivedOutside(String place, String reference) {
		if (!this.status.isOpen()) {
			return false;
		}
		away(AssetAway.State.OUTSIDE, place, reference);
		return true;
	}

	/**
	 * A journey turned out to have been recorded by mistake. If it is the reason the asset is
	 * shown as away, the asset is no longer shown so.
	 * @return whether the entry is still open, so the mistake is worth noting on it
	 */
	boolean journeyWithdrawn(String reference) {
		if (!this.status.isOpen()) {
			return false;
		}
		if (reference.equals(this.awayReference)) {
			clearAway();
		}
		return true;
	}

	private void away(AssetAway.State state, String place, String reference) {
		String where = AssetDetails.tidy(place);
		String says = AssetDetails.tidy(reference);
		if (where == null || says == null) {
			throw new IllegalArgumentException("Being away needs the place and the record that says so.");
		}
		this.awayState = state;
		this.awayPlace = where;
		this.awayReference = says;
	}

	private void clearAway() {
		this.awayState = null;
		this.awayPlace = null;
		this.awayReference = null;
	}

	/** The asset was given to someone: one that was waiting in store is now in use. */
	void handedOut() {
		requireOpen();
		if (this.status == AssetStatus.IN_STORE) {
			this.status = AssetStatus.IN_USE;
		}
	}

	/** The asset was taken back from whoever held it: one that was in use is now in store. */
	void takenBack() {
		requireOpen();
		if (this.status == AssetStatus.IN_USE) {
			this.status = AssetStatus.IN_STORE;
		}
	}

	/**
	 * Records that the asset has left the institution for good. The entry stays on record,
	 * keeps its inventory number, and can no longer change.
	 * @param today the current date where the institution is
	 */
	void dispose(AssetDisposal disposal, LocalDate today) {
		requireOpen();
		if (disposal.disposedOn() == null || disposal.method() == null || disposal.reason() == null) {
			throw new IllegalArgumentException("A disposal needs the day, the method and the reason.");
		}
		if (disposal.disposedOn().isAfter(today)) {
			throw new InvalidRequestException("asset.date-in-future",
					"An asset cannot have been disposed of in the future. Record it once it has left.");
		}
		if (this.purchasedOn != null && disposal.disposedOn().isBefore(this.purchasedOn)) {
			throw new ConflictException("asset.disposed-before-purchase",
					"The asset was bought on " + this.purchasedOn + ". It cannot have been disposed of on "
							+ disposal.disposedOn() + ", before that. Correct whichever is wrong.");
		}
		this.status = AssetStatus.DISPOSED;
		clearAway();
		this.disposedOn = disposal.disposedOn();
		this.disposalMethod = disposal.method();
		this.disposalReason = disposal.reason();
		this.disposalReference = disposal.reference();
	}

	/** Nothing more can be done to an asset that has left, or to an entry that was made by mistake. */
	void requireOpen() {
		if (this.status == AssetStatus.WITHDRAWN) {
			throw new ConflictException("asset.withdrawn",
					"This entry was withdrawn as made by mistake. It can no longer be changed.");
		}
		if (this.status == AssetStatus.DISPOSED) {
			throw new ConflictException("asset.disposed",
					"This asset was disposed of on " + this.disposedOn + ". Its entry can no longer be changed.");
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

	/** Where the asset is while it is not at its location; {@code null} when it is there. */
	AssetAway getAway() {
		return (this.awayState != null) ? new AssetAway(this.awayState, this.awayPlace, this.awayReference) : null;
	}

	/** How the asset left the institution; {@code null} while it has not. */
	AssetDisposal getDisposal() {
		return (this.disposedOn != null) ? new AssetDisposal(this.disposedOn, this.disposalMethod,
				this.disposalReason, this.disposalReference) : null;
	}

	UUID getRegisteredBy() {
		return this.registeredBy;
	}

}
