package com.civicdesk.procurement;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.civicdesk.shared.error.ConflictException;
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
 * <p>The rules of a request live here: it starts as a draft that can be changed freely, what
 * it asks for is fixed once it is handed in, sending it back or cancelling it needs a reason,
 * and a cancelled request is final. Its lines and its quotations are kept beside it, in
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
	 * Moves the request to another stage.
	 *
	 * <p>Handing it in needs at least one item. Sending it back to be changed, or cancelling
	 * it, needs a note saying why.
	 * @param note what there is to say about the move
	 * @param lines how many items the request asks for
	 * @return the stage it was at before
	 */
	ProcurementStatus moveTo(ProcurementStatus to, String note, long lines, Instant now) {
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
		switch (to) {
			case SUBMITTED -> {
				if (lines < 1) {
					throw new ConflictException("procurement.items-required",
							this.requestNumber + " does not say what is to be bought. Add at least one item.");
				}
				this.submittedAt = now;
			}
			case DRAFT -> {
				if (tidy(note) == null) {
					throw new InvalidRequestException("procurement.note-required",
							"Say why the request is sent back to be changed.");
				}
				this.submittedAt = null;
			}
			case CANCELLED -> {
				if (tidy(note) == null) {
					throw new InvalidRequestException("procurement.note-required",
							"Say why the request is cancelled.");
				}
				this.cancelledReason = tidy(note);
			}
		}
		this.status = to;
		return from;
	}

	/** Refuses unless the request is still a draft: only a draft says something else afterwards. */
	void requireDraft() {
		requireOpen();
		if (this.status != ProcurementStatus.DRAFT) {
			throw new ConflictException("procurement.not-draft", this.requestNumber
					+ " has been handed in, so what it asks for is fixed. Send it back to DRAFT to change it.");
		}
	}

	/** Refuses if nothing more can be done to the request. */
	void requireOpen() {
		if (this.status == ProcurementStatus.CANCELLED) {
			throw new ConflictException("procurement.cancelled",
					this.requestNumber + " was cancelled. Nothing more can be changed on it.");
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

}
