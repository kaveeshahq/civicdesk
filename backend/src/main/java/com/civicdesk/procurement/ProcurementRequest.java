package com.civicdesk.procurement;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.ForbiddenException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * A request for something to be bought: what kind of thing, why, for which department, and by
 * when.
 *
 * <p>The rules of a request live here. It starts as a draft that can be changed freely, and
 * what it asks for is fixed once it is handed in. It is then approved in two steps, first by
 * the department it is for and then by the institution, and nobody decides a request they
 * asked for themselves. Once approved it is ordered, received and closed. On the way it can be
 * sent back to be changed, rejected or cancelled, each with a reason; a request that is
 * rejected, cancelled or closed is final. Its lines and its quotations are kept beside it, in
 * records of their own.
 */
@Entity
@Table(name = "procurement_request")
class ProcurementRequest extends InstitutionScopedEntity {

	@Column(name = "request_number", updatable = false, nullable = false, length = 20)
	private String requestNumber;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private ProcurementStatus status;

	@Enumerated(EnumType.STRING)
	@Column(name = "kind", nullable = false, length = 20)
	private ProcurementKind kind;

	@Column(name = "title", nullable = false, length = 200)
	private String title;

	@Column(name = "justification", nullable = false, length = 4000)
	private String justification;

	@Column(name = "department_id", nullable = false)
	private UUID departmentId;

	@Column(name = "needed_by")
	private LocalDate neededBy;

	@Column(name = "case_id")
	private UUID caseId;

	@Column(name = "asset_id")
	private UUID assetId;

	@Column(name = "requested_by", updatable = false, nullable = false)
	private UUID requestedBy;

	@Column(name = "submitted_at")
	private Instant submittedAt;

	@Column(name = "cancelled_reason", length = 500)
	private String cancelledReason;

	@Column(name = "department_approved_by")
	private UUID departmentApprovedBy;

	@Column(name = "department_approved_at")
	private Instant departmentApprovedAt;

	@Column(name = "department_approval_note", length = 500)
	private String departmentApprovalNote;

	@Column(name = "approved_by")
	private UUID approvedBy;

	@Column(name = "approved_at")
	private Instant approvedAt;

	@Column(name = "approval_note", length = 500)
	private String approvalNote;

	@Column(name = "approved_quotation_id")
	private UUID approvedQuotationId;

	@Column(name = "approved_amount", precision = 14, scale = 2)
	private BigDecimal approvedAmount;

	@Column(name = "rejected_by")
	private UUID rejectedBy;

	@Column(name = "rejected_at")
	private Instant rejectedAt;

	@Column(name = "rejected_reason", length = 500)
	private String rejectedReason;

	@Column(name = "order_reference", length = 100)
	private String orderReference;

	@Column(name = "ordered_on")
	private LocalDate orderedOn;

	@Column(name = "expected_on")
	private LocalDate expectedOn;

	@Column(name = "received_on")
	private LocalDate receivedOn;

	@Column(name = "receipt_reference", length = 100)
	private String receiptReference;

	@Column(name = "closing_note", length = 500)
	private String closingNote;

	protected ProcurementRequest() {
	}

	/**
	 * Starts a new request, as a draft.
	 * @param requestedBy the membership of whoever asks
	 * @param today the present day; something cannot be needed by a day that has passed
	 */
	static ProcurementRequest draft(String requestNumber, ProcurementDetails details, UUID requestedBy,
			LocalDate today) {
		if (requestNumber == null || requestedBy == null) {
			throw new IllegalArgumentException("A request needs its number and who asks.");
		}
		ProcurementRequest request = new ProcurementRequest();
		request.requestNumber = requestNumber;
		request.status = ProcurementStatus.DRAFT;
		request.requestedBy = requestedBy;
		request.apply(details, today);
		return request;
	}

	/**
	 * Changes what a draft says, and reports what changed. A day it is needed by that stays as
	 * it was is not checked again.
	 * @param names gives the words for a department, case or asset, for the list of changes
	 * @return each changed detail; empty if nothing changed
	 */
	List<String> changeDetails(ProcurementDetails details, LocalDate today, Names names) {
		requireDraft();
		ProcurementRequest before = snapshot();
		apply(details, today);
		List<String> changes = new ArrayList<>();
		describe(changes, "Title", before.title, this.title);
		describe(changes, "Kind", before.kind.label(), this.kind.label());
		if (!Objects.equals(before.justification, this.justification)) {
			changes.add("Justification changed");
		}
		if (!Objects.equals(before.departmentId, this.departmentId)) {
			describe(changes, "Department", names.department().apply(before.departmentId),
					names.department().apply(this.departmentId));
		}
		describe(changes, "Needed by", (before.neededBy != null) ? before.neededBy.toString() : null,
				(this.neededBy != null) ? this.neededBy.toString() : null);
		if (!Objects.equals(before.caseId, this.caseId)) {
			describe(changes, "Case", (before.caseId != null) ? names.serviceCase().apply(before.caseId) : null,
					(this.caseId != null) ? names.serviceCase().apply(this.caseId) : null);
		}
		if (!Objects.equals(before.assetId, this.assetId)) {
			describe(changes, "Asset", (before.assetId != null) ? names.asset().apply(before.assetId) : null,
					(this.assetId != null) ? names.asset().apply(this.assetId) : null);
		}
		return changes;
	}

	private void apply(ProcurementDetails details, LocalDate today) {
		String heading = tidy(details.title());
		String why = tidy(details.justification());
		if (heading == null || why == null || details.kind() == null || details.departmentId() == null) {
			throw new IllegalArgumentException("A request needs a kind, a title, a justification and a department.");
		}
		if (details.neededBy() != null && !details.neededBy().equals(this.neededBy)
				&& details.neededBy().isBefore(today)) {
			throw new InvalidRequestException("procurement.needed-by-in-past",
					"Something cannot be needed by a day that has already passed.");
		}
		this.kind = details.kind();
		this.title = heading;
		this.justification = why;
		this.departmentId = details.departmentId();
		this.neededBy = details.neededBy();
		this.caseId = details.caseId();
		this.assetId = details.assetId();
	}

	private ProcurementRequest snapshot() {
		ProcurementRequest copy = new ProcurementRequest();
		copy.kind = this.kind;
		copy.title = this.title;
		copy.justification = this.justification;
		copy.departmentId = this.departmentId;
		copy.neededBy = this.neededBy;
		copy.caseId = this.caseId;
		copy.assetId = this.assetId;
		return copy;
	}

	/**
	 * Hands the request in, sends it back to be changed, cancels it or closes it. Approving,
	 * rejecting, ordering and receiving say more than a note, and have requests of their own.
	 *
	 * <p>Handing it in needs at least one item. Everything else needs a note: why it is sent
	 * back or cancelled, or what there is to say at the end. A request that is sent back is
	 * decided afresh when it is handed in again.
	 * @param note what there is to say about the move
	 * @param lines how many items the request asks for
	 * @return the stage it was at before
	 */
	ProcurementStatus moveTo(ProcurementStatus to, String note, long lines, Instant now) {
		ProcurementStatus from = requireMove(to);
		switch (to) {
			case SUBMITTED -> {
				if (lines < 1) {
					throw new ConflictException("procurement.items-required",
							this.requestNumber + " does not say what is to be bought. Add at least one item.");
				}
				this.submittedAt = now;
			}
			case DRAFT -> {
				requireNote(note, "Say why the request is sent back to be changed.");
				this.submittedAt = null;
				this.departmentApprovedBy = null;
				this.departmentApprovedAt = null;
				this.departmentApprovalNote = null;
			}
			case CANCELLED -> this.cancelledReason = requireNote(note, "Say why the request is cancelled.");
			case CLOSED -> this.closingNote = requireNote(note,
					"Say what there is to say at the end, such as where what was bought went.");
			default -> throw new IllegalArgumentException("A request becomes " + to + " through its own request.");
		}
		this.status = to;
		return from;
	}

	/**
	 * The first step: the department the request is for agrees to it.
	 * @param by the membership of whoever decides; never whoever asked
	 */
	void approveForDepartment(UUID by, String note, Instant now) {
		requireMove(ProcurementStatus.DEPARTMENT_APPROVED);
		requireNotOwn(by);
		this.departmentApprovedBy = by;
		this.departmentApprovedAt = now;
		this.departmentApprovalNote = tidy(note);
		this.status = ProcurementStatus.DEPARTMENT_APPROVED;
	}

	/**
	 * The final step: the institution approves buying from the supplier of one quotation, for
	 * the amount that quotation says now. The amount is kept, whatever becomes of the quotation.
	 * @param by the membership of whoever decides; never whoever asked
	 * @param quotation the quotation the request recommends
	 */
	void approve(UUID by, String note, ProcurementQuotation quotation, Instant now) {
		requireMove(ProcurementStatus.APPROVED);
		requireNotOwn(by);
		this.approvedBy = by;
		this.approvedAt = now;
		this.approvalNote = tidy(note);
		this.approvedQuotationId = quotation.getId();
		this.approvedAmount = quotation.getAmount();
		this.status = ProcurementStatus.APPROVED;
	}

	/**
	 * Refuses the request, at either step. It ends here; what is still wanted is asked for anew.
	 * @param by the membership of whoever decides; never whoever asked
	 * @return the stage it was at before
	 */
	ProcurementStatus reject(UUID by, String reason, Instant now) {
		ProcurementStatus from = requireMove(ProcurementStatus.REJECTED);
		requireNotOwn(by);
		this.rejectedReason = requireNote(reason, "Say why the request is rejected.");
		this.rejectedBy = by;
		this.rejectedAt = now;
		this.status = ProcurementStatus.REJECTED;
		return from;
	}

	/**
	 * Notes that what the request asks for was ordered.
	 * @param reference the purchase order, as the institution numbers it
	 * @param expectedOn when the supplier is to deliver, if that is known
	 */
	void order(String reference, LocalDate orderedOn, LocalDate expectedOn, LocalDate today) {
		requireMove(ProcurementStatus.ORDERED);
		if (tidy(reference) == null || orderedOn == null) {
			throw new IllegalArgumentException("An order needs its reference and its day.");
		}
		if (orderedOn.isAfter(today)) {
			throw new InvalidRequestException("procurement.order-date-in-future",
					"An order cannot have been placed in the future. Record it once it is placed.");
		}
		if (expectedOn != null && expectedOn.isBefore(orderedOn)) {
			throw new InvalidRequestException("procurement.expected-before-order", "The delivery is said to be due on "
					+ expectedOn + ", before the order was placed on " + orderedOn + ". Correct whichever is wrong.");
		}
		this.orderReference = tidy(reference);
		this.orderedOn = orderedOn;
		this.expectedOn = expectedOn;
		this.status = ProcurementStatus.ORDERED;
	}

	/**
	 * Notes that what was ordered arrived, all of it.
	 * @param reference the delivery note, invoice or goods received note, if there is one
	 */
	void receive(LocalDate receivedOn, String reference, LocalDate today) {
		requireMove(ProcurementStatus.RECEIVED);
		if (receivedOn == null) {
			throw new IllegalArgumentException("A receipt needs its day.");
		}
		if (receivedOn.isAfter(today)) {
			throw new InvalidRequestException("procurement.receipt-date-in-future",
					"Nothing can have arrived in the future. Record it once it is here.");
		}
		if (receivedOn.isBefore(this.orderedOn)) {
			throw new InvalidRequestException("procurement.receipt-before-order", "It is said to have arrived on "
					+ receivedOn + ", before it was ordered on " + this.orderedOn + ". Correct whichever is wrong.");
		}
		this.receivedOn = receivedOn;
		this.receiptReference = tidy(reference);
		this.status = ProcurementStatus.RECEIVED;
	}

	/**
	 * Refuses unless the request can become the given stage from where it is.
	 * @return the stage it is at
	 */
	ProcurementStatus requireMove(ProcurementStatus to) {
		ProcurementStatus from = this.status;
		if (!from.next().contains(to)) {
			throw new ConflictException("procurement.invalid-status-transition",
					"A request that is " + from.inWords() + " cannot become " + to.inWords() + ". "
							+ (from.next().isEmpty() ? "Nothing more can be done to it."
									: "From here it can become: " + from.next()
										.stream()
										.map(ProcurementStatus::name)
										.collect(Collectors.joining(", ")) + "."));
		}
		return from;
	}

	private void requireNotOwn(UUID by) {
		if (this.requestedBy.equals(by)) {
			throw new ForbiddenException("procurement.own-request",
					"You asked for " + this.requestNumber + " yourself, so somebody else decides it.");
		}
	}

	private static String requireNote(String note, String asking) {
		String said = tidy(note);
		if (said == null) {
			throw new InvalidRequestException("procurement.note-required", asking);
		}
		return said;
	}

	/** Refuses unless the request is still a draft: only a draft says something else afterwards. */
	void requireDraft() {
		requireOpen();
		if (this.status != ProcurementStatus.DRAFT) {
			throw new ConflictException("procurement.not-draft",
					this.requestNumber + (this.status.awaitsDecision()
							? " has been handed in, so what it asks for is fixed. Send it back to DRAFT to change it."
							: " is " + this.status.inWords() + ", so what it asks for is fixed."));
		}
	}

	/** Refuses if nothing more can be done to the request. */
	void requireOpen() {
		switch (this.status) {
			case CANCELLED -> throw new ConflictException("procurement.cancelled",
					this.requestNumber + " was cancelled. Nothing more can be changed on it.");
			case REJECTED -> throw new ConflictException("procurement.rejected",
					this.requestNumber + " was rejected. Nothing more can be changed on it.");
			case CLOSED -> throw new ConflictException("procurement.closed",
					this.requestNumber + " is closed. Nothing more can be changed on it.");
			default -> {
			}
		}
	}

	/**
	 * Refuses once the request has its final approval: it was given on the quotations as they
	 * stood, so they stay as they are.
	 */
	void requireQuotationsOpen() {
		requireOpen();
		if (this.status.isApproved()) {
			throw new ConflictException("procurement.quotations-fixed", this.requestNumber
					+ " has been approved on its quotations as they stood, so they can no longer be changed.");
		}
	}

	/** Whether the request was handed in and not taken back since. */
	boolean wasSubmitted() {
		return this.submittedAt != null;
	}

	/** The request as people refer to it: "PR-2026-0003: Replacement power supply". */
	String described() {
		return this.requestNumber + ": " + this.title;
	}

	private static void describe(List<String> changes, String what, String before, String after) {
		if (!Objects.equals(before, after)) {
			changes.add(what + ": " + ((before != null) ? before : "(none)") + " → "
					+ ((after != null) ? after : "(none)"));
		}
	}

	static String tidy(String text) {
		return (text == null || text.isBlank()) ? null : text.strip();
	}

	/**
	 * The words for what a request points at, for its list of changes.
	 *
	 * @param department gives a department's name
	 * @param serviceCase gives a case's number
	 * @param asset gives an asset's number
	 */
	record Names(Function<UUID, String> department, Function<UUID, String> serviceCase,
			Function<UUID, String> asset) {
	}

	String getRequestNumber() {
		return this.requestNumber;
	}

	ProcurementStatus getStatus() {
		return this.status;
	}

	ProcurementKind getKind() {
		return this.kind;
	}

	String getTitle() {
		return this.title;
	}

	String getJustification() {
		return this.justification;
	}

	UUID getDepartmentId() {
		return this.departmentId;
	}

	LocalDate getNeededBy() {
		return this.neededBy;
	}

	UUID getCaseId() {
		return this.caseId;
	}

	UUID getAssetId() {
		return this.assetId;
	}

	UUID getRequestedBy() {
		return this.requestedBy;
	}

	Instant getSubmittedAt() {
		return this.submittedAt;
	}

	String getCancelledReason() {
		return this.cancelledReason;
	}

	UUID getDepartmentApprovedBy() {
		return this.departmentApprovedBy;
	}

	Instant getDepartmentApprovedAt() {
		return this.departmentApprovedAt;
	}

	String getDepartmentApprovalNote() {
		return this.departmentApprovalNote;
	}

	UUID getApprovedBy() {
		return this.approvedBy;
	}

	Instant getApprovedAt() {
		return this.approvedAt;
	}

	String getApprovalNote() {
		return this.approvalNote;
	}

	UUID getApprovedQuotationId() {
		return this.approvedQuotationId;
	}

	BigDecimal getApprovedAmount() {
		return this.approvedAmount;
	}

	UUID getRejectedBy() {
		return this.rejectedBy;
	}

	Instant getRejectedAt() {
		return this.rejectedAt;
	}

	String getRejectedReason() {
		return this.rejectedReason;
	}

	String getOrderReference() {
		return this.orderReference;
	}

	LocalDate getOrderedOn() {
		return this.orderedOn;
	}

	LocalDate getExpectedOn() {
		return this.expectedOn;
	}

	LocalDate getReceivedOn() {
		return this.receivedOn;
	}

	String getReceiptReference() {
		return this.receiptReference;
	}

	String getClosingNote() {
		return this.closingNote;
	}

}
