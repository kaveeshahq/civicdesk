package com.civicdesk.transfer;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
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
 * <p>The equipment is described in words, and may also name its entry in the asset register.
 * Places, the member who asked and the case it belongs to are referred to by id, so a transfer
 * can only point at things of its own institution.
 * The people who hand the item over, carry it and take it in are named in words.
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

	@Column(name = "dispatched_on")
	private LocalDate dispatchedOn;

	@Column(name = "handed_over_by", length = 200)
	private String handedOverBy;

	@Column(name = "carried_by", length = 200)
	private String carriedBy;

	@Column(name = "dispatch_note", length = 1000)
	private String dispatchNote;

	@Column(name = "received_on")
	private LocalDate receivedOn;

	@Column(name = "received_by", length = 200)
	private String receivedBy;

	@Column(name = "receipt_note", length = 1000)
	private String receiptNote;

	@Column(name = "closed_reason", length = 500)
	private String closedReason;

	@Column(name = "case_id")
	private UUID caseId;

	@Column(name = "asset_id")
	private UUID assetId;

	@Column(name = "return_of", updatable = false)
	private UUID returnOf;

	@Column(name = "handed_back_to", length = 200)
	private String handedBackTo;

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
	 * Asks for an item to be sent back to where it came from. The return is a transfer of its
	 * own: the same item, travelling the same route the other way, and belonging to the same
	 * case. Only an item that has arrived can be sent back.
	 * @param original the transfer that brought the item here
	 * @param accessories what travels back with it; if not said, what came with it
	 * @param requestedBy the membership of whoever asked
	 */
	static EquipmentTransfer returning(EquipmentTransfer original, String transferNumber, String reason,
			String accessories, UUID requestedBy) {
		original.requireOpen();
		if (original.isReturn()) {
			throw new ConflictException("transfer.is-return",
					"This transfer is itself a return. To send the item out again, ask for a new transfer.");
		}
		if (original.status != TransferStatus.RECEIVED) {
			throw new ConflictException("transfer.not-received",
					"Only an item that has arrived can be sent back. This transfer is " + original.status + ".");
		}
		String travelsBack = TransferDetails.tidy(accessories);
		EquipmentTransfer transfer = request(transferNumber,
				new TransferDetails(original.itemDescription, original.itemIdentifier,
						(travelsBack != null) ? travelsBack : original.accessories, reason, original.getTo(),
						original.getFrom(), original.assetId),
				requestedBy);
		transfer.returnOf = original.getId();
		transfer.caseId = original.caseId;
		return transfer;
	}

	/**
	 * Corrects what the transfer says. Once the item has left, where it came from and where it
	 * is going are facts and can no longer be changed; everything else still can.
	 * @param placeNames gives a place its name, for describing a change of route
	 * @param assetNumbers gives an asset its number, for describing a change of asset
	 * @return what changed, one line per detail, in words fit for the transfer's history;
	 * empty if the new details are the same as the old
	 */
	List<String> changeDetails(TransferDetails details, Function<TransferPlace, String> placeNames,
			Function<UUID, String> assetNumbers) {
		requireOpen();
		check(details);
		boolean routeChanged = !getFrom().equals(details.from()) || !getTo().equals(details.to());
		if (routeChanged && isReturn()) {
			throw new ConflictException("transfer.route-fixed",
					"A return goes back the way the item came, so where it comes from and where it is going cannot"
							+ " be changed. To send the item somewhere else, withdraw this return and ask for a new"
							+ " transfer.");
		}
		if (routeChanged && this.status.hasLeft()) {
			throw new ConflictException("transfer.route-fixed",
					"The item has already left, so where it came from and where it is going can no longer be"
							+ " changed. If the transfer was entered wrongly, withdraw it and enter it again.");
		}
		boolean assetChanged = !Objects.equals(this.assetId, details.assetId());
		if (assetChanged && (isReturn() || this.status.hasLeft())) {
			throw new ConflictException("transfer.asset-fixed", isReturn()
					? "A return carries the same item back, so the asset it names cannot be changed."
					: "The item has already left, and the asset it names has been following it, so the asset can"
							+ " no longer be changed. If the transfer was entered wrongly, withdraw it and enter it"
							+ " again.");
		}
		List<String> changes = new ArrayList<>();
		if (assetChanged) {
			changes.add("Asset: " + ((this.assetId != null) ? assetNumbers.apply(this.assetId) : "(none)") + " → "
					+ ((details.assetId() != null) ? assetNumbers.apply(details.assetId()) : "(none)"));
		}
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

	/**
	 * Records that the item has left.
	 * @param today the current date where the institution is
	 */
	void dispatch(TransferDispatch dispatch, LocalDate today) {
		requireOpen();
		if (this.status != TransferStatus.REQUESTED) {
			throw new ConflictException("transfer.already-dispatched", "This transfer has already been dispatched.");
		}
		check(dispatch, today);
		apply(dispatch);
		this.status = TransferStatus.DISPATCHED;
	}

	/**
	 * Corrects what was recorded when the item left.
	 * @return what changed, in words fit for the transfer's history; empty if nothing did
	 */
	List<String> correctDispatch(TransferDispatch dispatch, LocalDate today) {
		requireOpen();
		requireLeft();
		check(dispatch, today);
		if (this.receivedOn != null) {
			requireNotReceivedBeforeDispatched(dispatch.dispatchedOn(), this.receivedOn);
		}
		List<String> changes = new ArrayList<>();
		describe(changes, "Dispatched on", this.dispatchedOn, dispatch.dispatchedOn());
		describe(changes, "Handed over by", this.handedOverBy, dispatch.handedOverBy());
		describe(changes, "Carried by", this.carriedBy, dispatch.carriedBy());
		if (!Objects.equals(this.dispatchNote, dispatch.note())) {
			changes.add("Dispatch note changed");
		}
		apply(dispatch);
		return changes;
	}

	/**
	 * Records that the item has arrived and who took it in. Only an item that left can arrive.
	 * @param today the current date where the institution is
	 */
	void receive(TransferReceipt receipt, LocalDate today) {
		requireOpen();
		requireLeft();
		if (this.status == TransferStatus.RECEIVED) {
			throw new ConflictException("transfer.already-received", "This transfer has already been received.");
		}
		check(receipt, today);
		apply(receipt);
		this.status = TransferStatus.RECEIVED;
	}

	/**
	 * Corrects what was recorded when the item arrived.
	 * @return what changed, in words fit for the transfer's history; empty if nothing did
	 */
	List<String> correctReceipt(TransferReceipt receipt, LocalDate today) {
		requireOpen();
		if (this.status != TransferStatus.RECEIVED) {
			throw new ConflictException("transfer.not-received",
					"Only a transfer that was received has receipt details.");
		}
		check(receipt, today);
		List<String> changes = new ArrayList<>();
		describe(changes, "Received on", this.receivedOn, receipt.receivedOn());
		describe(changes, "Received by", this.receivedBy, receipt.receivedBy());
		describe(changes, "Handed back to", this.handedBackTo, receipt.handedBackTo());
		if (!Objects.equals(this.receiptNote, receipt.note())) {
			changes.add("Receipt note changed");
		}
		apply(receipt);
		return changes;
	}

	/**
	 * Calls the move off. Only possible while the item is still where it was: once it has
	 * left, the transfer has to be followed to its end.
	 */
	void cancel(String reason) {
		requireOpen();
		if (this.status != TransferStatus.REQUESTED) {
			throw new ConflictException("transfer.already-dispatched",
					"The item has already left, so the transfer can no longer be cancelled. If it was entered by"
							+ " mistake, withdraw it.");
		}
		this.closedReason = required(reason);
		this.status = TransferStatus.CANCELLED;
	}

	/**
	 * Marks the transfer as entered by mistake. It stays on record, with whatever it said, and
	 * nothing more can be done to it.
	 */
	void withdraw(String reason) {
		requireOpen();
		this.closedReason = required(reason);
		this.status = TransferStatus.WITHDRAWN;
	}

	/**
	 * Says which case the transfer belongs to. A transfer belongs to one case at most.
	 * @return whether this changed anything; linking to the same case again does not
	 */
	boolean linkToCase(UUID caseId) {
		requireOpen();
		if (caseId.equals(this.caseId)) {
			return false;
		}
		if (this.caseId != null) {
			throw new ConflictException("transfer.already-linked",
					"This transfer already belongs to another case. Take that link off first.");
		}
		this.caseId = caseId;
		return true;
	}

	/** @return the case the transfer belonged to */
	UUID unlinkFromCase() {
		requireOpen();
		if (this.caseId == null) {
			throw new NotFoundException("transfer.case-not-linked", "This transfer is not linked to a case.");
		}
		UUID previous = this.caseId;
		this.caseId = null;
		return previous;
	}

	/** @throws ConflictException if the transfer was cancelled or withdrawn */
	void requireOpen() {
		if (this.status == TransferStatus.CANCELLED) {
			throw new ConflictException("transfer.cancelled",
					"This transfer was cancelled and can no longer be changed.");
		}
		if (this.status == TransferStatus.WITHDRAWN) {
			throw new ConflictException("transfer.withdrawn",
					"This transfer was entered by mistake and can no longer be changed.");
		}
	}

	private void requireLeft() {
		if (!this.status.hasLeft()) {
			throw new ConflictException("transfer.not-dispatched",
					"The item has not been dispatched yet. Record the dispatch first.");
		}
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

	private static void check(TransferDispatch dispatch, LocalDate today) {
		if (dispatch.dispatchedOn() == null || dispatch.handedOverBy() == null) {
			throw new IllegalArgumentException("A dispatch needs the day the item left and who handed it over.");
		}
		if (dispatch.dispatchedOn().isAfter(today)) {
			throw new InvalidRequestException("transfer.date-in-future",
					"An item cannot have been dispatched in the future.");
		}
	}

	private void check(TransferReceipt receipt, LocalDate today) {
		if (receipt.receivedOn() == null || receipt.receivedBy() == null) {
			throw new IllegalArgumentException("A receipt needs the day the item arrived and who took it in.");
		}
		if (receipt.receivedOn().isAfter(today)) {
			throw new InvalidRequestException("transfer.date-in-future",
					"An item cannot have been received in the future.");
		}
		if (receipt.handedBackTo() != null && !isReturn()) {
			throw new InvalidRequestException("transfer.not-a-return",
					"Only an item that has come back can be handed back to someone. This transfer is not a return.");
		}
		requireNotReceivedBeforeDispatched(this.dispatchedOn, receipt.receivedOn());
	}

	private static void requireNotReceivedBeforeDispatched(LocalDate dispatchedOn, LocalDate receivedOn) {
		if (receivedOn.isBefore(dispatchedOn)) {
			throw new ConflictException("transfer.received-before-dispatched",
					"The item was dispatched on " + dispatchedOn + " and received on " + receivedOn
							+ ". It cannot arrive before it left; correct whichever is wrong.");
		}
	}

	private static String required(String reason) {
		String tidied = TransferDetails.tidy(reason);
		if (tidied == null) {
			throw new IllegalArgumentException("A reason is needed.");
		}
		return tidied;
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
		this.assetId = details.assetId();
	}

	private void apply(TransferDispatch dispatch) {
		this.dispatchedOn = dispatch.dispatchedOn();
		this.handedOverBy = dispatch.handedOverBy();
		this.carriedBy = dispatch.carriedBy();
		this.dispatchNote = dispatch.note();
	}

	private void apply(TransferReceipt receipt) {
		this.receivedOn = receipt.receivedOn();
		this.receivedBy = receipt.receivedBy();
		this.handedBackTo = receipt.handedBackTo();
		this.receiptNote = receipt.note();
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

	/** What was recorded when the item left, or {@code null} if it has not. */
	TransferDispatch getDispatch() {
		return (this.dispatchedOn != null)
				? new TransferDispatch(this.dispatchedOn, this.handedOverBy, this.carriedBy, this.dispatchNote) : null;
	}

	/** What was recorded when the item arrived, or {@code null} if it has not. */
	TransferReceipt getReceipt() {
		return (this.receivedOn != null)
				? new TransferReceipt(this.receivedOn, this.receivedBy, this.handedBackTo, this.receiptNote) : null;
	}

	/** The transfer this one is the way back of, or {@code null} if it is not a return. */
	UUID getReturnOf() {
		return this.returnOf;
	}

	/** Whether this transfer takes an item back to where it came from. */
	boolean isReturn() {
		return this.returnOf != null;
	}

	/** Why the transfer was cancelled or withdrawn. */
	String getClosedReason() {
		return this.closedReason;
	}

	/** The asset in the register that is being moved, or {@code null}. */
	UUID getAssetId() {
		return this.assetId;
	}

	/** The case the transfer belongs to, or {@code null}. */
	UUID getCaseId() {
		return this.caseId;
	}

}
