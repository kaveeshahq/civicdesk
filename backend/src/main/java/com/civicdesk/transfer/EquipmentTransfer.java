package com.civicdesk.transfer;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * One piece of equipment moving from one place to another. All rules about what a transfer
 * must say, and when it may change, live in this class.
 *
 * <p>The equipment is described in words. Places and people are referred to by id, so a
 * transfer can only point at locations and members of its own institution.
 */
@Entity
@Table(name = "equipment_transfer")
class EquipmentTransfer extends InstitutionScopedEntity {

	@Column(name = "transfer_number", updatable = false, nullable = false, length = 20)
	private String transferNumber;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private TransferStatus status;

	@Column(name = "item_description", nullable = false, length = 300)
	private String itemDescription;

	@Column(name = "item_identifier", length = 100)
	private String itemIdentifier;

	@Column(name = "accessories", length = 500)
	private String accessories;

	@Column(name = "reason", nullable = false, length = 1000)
	private String reason;

	@Column(name = "from_location_id")
	private UUID fromLocationId;

	@Column(name = "from_place", length = 200)
	private String fromPlace;

	@Column(name = "to_location_id")
	private UUID toLocationId;

	@Column(name = "to_place", length = 200)
	private String toPlace;

	@Column(name = "requested_by", updatable = false, nullable = false)
	private UUID requestedBy;

	protected EquipmentTransfer() {
	}

	/**
	 * Asks for a piece of equipment to be moved. The transfer starts as
	 * {@link TransferStatus#REQUESTED}; the item has not gone anywhere yet.
	 * @param requestedBy the membership of whoever asked
	 */
	static EquipmentTransfer request(String transferNumber, TransferDetails details, UUID requestedBy) {
		check(details);
		EquipmentTransfer transfer = new EquipmentTransfer();
		transfer.transferNumber = transferNumber;
		transfer.status = TransferStatus.REQUESTED;
		transfer.requestedBy = requestedBy;
		transfer.apply(details);
		return transfer;
	}

	/**
	 * Corrects what the transfer says.
	 * @param placeNames gives a place its name, for describing a change of route
	 * @return what changed, one line per detail, in words fit for the transfer's history;
	 * empty if the new details are the same as the old
	 */
	List<String> changeDetails(TransferDetails details, Function<TransferPlace, String> placeNames) {
		check(details);
		List<String> changes = new ArrayList<>();
		describe(changes, "Item", this.itemDescription, details.itemDescription());
		describe(changes, "Serial or inventory number", this.itemIdentifier, details.itemIdentifier());
		describe(changes, "Accessories", this.accessories, details.accessories());
		if (!Objects.equals(this.reason, details.reason())) {
			// Too long to quote twice; the transfer itself shows the new one.
			changes.add("Reason changed");
		}
		if (!getFrom().equals(details.from())) {
			changes.add("From: " + placeNames.apply(getFrom()) + " → " + placeNames.apply(details.from()));
		}
		if (!getTo().equals(details.to())) {
			changes.add("To: " + placeNames.apply(getTo()) + " → " + placeNames.apply(details.to()));
		}
		apply(details);
		return changes;
	}

	/** What every transfer must say, and which journeys make sense. */
	private static void check(TransferDetails details) {
		if (details.itemDescription() == null || details.reason() == null) {
			throw new IllegalArgumentException("A transfer needs the item and the reason for moving it.");
		}
		details.from().requireNamedOneWay("coming from");
		details.to().requireNamedOneWay("going to");
		if (details.from().isOutside() && details.to().isOutside()) {
			throw new InvalidRequestException("transfer.both-outside",
					"At least one end of a transfer must be one of the institution's own locations.");
		}
		if (details.from().equals(details.to())) {
			throw new InvalidRequestException("transfer.same-place",
					"The item cannot be transferred to the place it is already in.");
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

	private void apply(TransferDetails details) {
		this.itemDescription = details.itemDescription();
		this.itemIdentifier = details.itemIdentifier();
		this.accessories = details.accessories();
		this.reason = details.reason();
		this.fromLocationId = details.from().locationId();
		this.fromPlace = details.from().outsidePlace();
		this.toLocationId = details.to().locationId();
		this.toPlace = details.to().outsidePlace();
	}

	/** The item in a few words, for people who see the transfer mentioned elsewhere. */
	String described() {
		return this.transferNumber + ": " + this.itemDescription
				+ ((this.itemIdentifier != null) ? " (" + this.itemIdentifier + ")" : "");
	}

	String getTransferNumber() {
		return this.transferNumber;
	}

	TransferStatus getStatus() {
		return this.status;
	}

	String getItemDescription() {
		return this.itemDescription;
	}

	String getItemIdentifier() {
		return this.itemIdentifier;
	}

	String getAccessories() {
		return this.accessories;
	}

	String getReason() {
		return this.reason;
	}

	/** Where the item is coming from. */
	TransferPlace getFrom() {
		return new TransferPlace(this.fromLocationId, this.fromPlace);
	}

	/** Where the item is going. */
	TransferPlace getTo() {
		return new TransferPlace(this.toLocationId, this.toPlace);
	}

	UUID getRequestedBy() {
		return this.requestedBy;
	}

}
