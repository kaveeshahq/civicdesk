package com.civicdesk.procurement;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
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
import jakarta.persistence.Table;

/**
 * What a supplier offered for a request: who, for how much, when, and until when the offer
 * stands.
 *
 * <p>A quotation added by mistake is withdrawn, not deleted: it stays on record with who
 * withdrew it, when and why, and no longer counts. One quotation of a request can be marked as
 * the one to go with.
 */
@Entity
@Table(name = "procurement_quotation")
class ProcurementQuotation extends InstitutionScopedEntity {

	/** How many quotations a request can have at a time, not counting withdrawn ones. */
	static final int MAX_PER_REQUEST = 20;

	@Column(name = "request_id", updatable = false, nullable = false)
	private UUID requestId;

	@Column(name = "supplier", nullable = false, length = 200)
	private String supplier;

	@Column(name = "supplier_reference", length = 100)
	private String supplierReference;

	@Column(name = "quoted_on", nullable = false)
	private LocalDate quotedOn;

	@Column(name = "amount", nullable = false, precision = 14, scale = 2)
	private BigDecimal amount;

	@Column(name = "valid_until")
	private LocalDate validUntil;

	@Column(name = "note", length = 1000)
	private String note;

	@Column(name = "added_by", updatable = false, nullable = false)
	private UUID addedBy;

	@Column(name = "recommended", nullable = false)
	private boolean recommended;

	@Column(name = "recommended_reason", length = 1000)
	private String recommendedReason;

	@Column(name = "withdrawn_by")
	private UUID withdrawnBy;

	@Column(name = "withdrawn_at")
	private Instant withdrawnAt;

	@Column(name = "withdrawn_reason", length = 500)
	private String withdrawnReason;

	protected ProcurementQuotation() {
	}

	/**
	 * Adds a supplier's offer to a request.
	 * @param addedBy the membership of whoever entered it
	 * @param today the present day; an offer cannot have been made in the future
	 */
	static ProcurementQuotation add(UUID requestId, QuotationDetails details, UUID addedBy, LocalDate today) {
		if (requestId == null || addedBy == null) {
			throw new IllegalArgumentException("A quotation belongs to a request and is entered by someone.");
		}
		ProcurementQuotation quotation = new ProcurementQuotation();
		quotation.requestId = requestId;
		quotation.addedBy = addedBy;
		quotation.apply(details, today);
		return quotation;
	}

	/**
	 * Corrects what the quotation says, and reports what changed.
	 * @return each changed detail; empty if nothing changed
	 */
	List<String> change(QuotationDetails details, LocalDate today) {
		requireNotWithdrawn();
		String supplierBefore = this.supplier;
		String referenceBefore = this.supplierReference;
		LocalDate quotedBefore = this.quotedOn;
		BigDecimal amountBefore = this.amount;
		LocalDate validBefore = this.validUntil;
		String noteBefore = this.note;
		apply(details, today);
		List<String> changes = new ArrayList<>();
		describe(changes, "Supplier", supplierBefore, this.supplier);
		describe(changes, "Supplier's reference", referenceBefore, this.supplierReference);
		describe(changes, "Quoted on", quotedBefore.toString(), this.quotedOn.toString());
		if (amountBefore.compareTo(this.amount) != 0) {
			describe(changes, "Amount", Money.rupees(amountBefore), Money.rupees(this.amount));
		}
		describe(changes, "Valid until", (validBefore != null) ? validBefore.toString() : null,
				(this.validUntil != null) ? this.validUntil.toString() : null);
		if (!Objects.equals(noteBefore, this.note)) {
			changes.add((noteBefore == null) ? "Note added" : (this.note == null) ? "Note removed" : "Note changed");
		}
		return changes;
	}

	private void apply(QuotationDetails details, LocalDate today) {
		String from = ProcurementRequest.tidy(details.supplier());
		if (from == null || details.quotedOn() == null || details.amount() == null
				|| details.amount().signum() <= 0) {
			throw new IllegalArgumentException("A quotation says who offered, when, and for how much.");
		}
		if (details.quotedOn().isAfter(today)) {
			throw new InvalidRequestException("procurement.quotation-date-in-future",
					"A quotation cannot have been made on a day that has not come yet.");
		}
		if (details.validUntil() != null && details.validUntil().isBefore(details.quotedOn())) {
			throw new InvalidRequestException("procurement.quotation-validity-before-date",
					"A quotation cannot stop being valid before the day it was made.");
		}
		this.supplier = from;
		this.supplierReference = ProcurementRequest.tidy(details.supplierReference());
		this.quotedOn = details.quotedOn();
		this.amount = details.amount().setScale(2, RoundingMode.HALF_UP);
		this.validUntil = details.validUntil();
		this.note = ProcurementRequest.tidy(details.note());
	}

	/**
	 * Marks the quotation as the one to go with.
	 * @param reason why this one; needed when it is not the cheapest
	 * @return whether this changed anything
	 */
	boolean recommend(String reason) {
		requireNotWithdrawn();
		String why = ProcurementRequest.tidy(reason);
		if (this.recommended && Objects.equals(this.recommendedReason, why)) {
			return false;
		}
		this.recommended = true;
		this.recommendedReason = why;
		return true;
	}

	/** Takes back the mark as the one to go with. */
	void stopRecommending() {
		this.recommended = false;
		this.recommendedReason = null;
	}

	/**
	 * Marks the quotation as added by mistake. It is no longer recommended.
	 * @param by the membership of whoever withdrew it
	 */
	void withdraw(String reason, UUID by, Instant now) {
		requireNotWithdrawn();
		String why = ProcurementRequest.tidy(reason);
		if (why == null || by == null || now == null) {
			throw new IllegalArgumentException("Withdrawing a quotation needs a reason, and who did so and when.");
		}
		stopRecommending();
		this.withdrawnReason = why;
		this.withdrawnBy = by;
		this.withdrawnAt = now;
	}

	void requireNotWithdrawn() {
		if (isWithdrawn()) {
			throw new ConflictException("procurement.quotation-withdrawn",
					"The quotation from " + this.supplier + " was withdrawn. It can no longer be changed.");
		}
	}

	boolean isWithdrawn() {
		return this.withdrawnAt != null;
	}

	/** Whether the supplier's offer no longer stands on the given day. */
	boolean isExpired(LocalDate today) {
		return this.validUntil != null && this.validUntil.isBefore(today);
	}

	/** The quotation in a few words: "Lanka Computers, Rs 12,500.00 (ref Q-118)". */
	String described() {
		return this.supplier + ", " + Money.rupees(this.amount)
				+ ((this.supplierReference != null) ? " (ref " + this.supplierReference + ")" : "");
	}

	private static void describe(List<String> changes, String what, String before, String after) {
		if (!Objects.equals(before, after)) {
			changes.add(what + ": " + ((before != null) ? before : "(none)") + " → "
					+ ((after != null) ? after : "(none)"));
		}
	}

	UUID getRequestId() {
		return this.requestId;
	}

	String getSupplier() {
		return this.supplier;
	}

	String getSupplierReference() {
		return this.supplierReference;
	}

	LocalDate getQuotedOn() {
		return this.quotedOn;
	}

	BigDecimal getAmount() {
		return this.amount;
	}

	LocalDate getValidUntil() {
		return this.validUntil;
	}

	String getNote() {
		return this.note;
	}

	UUID getAddedBy() {
		return this.addedBy;
	}

	boolean isRecommended() {
		return this.recommended;
	}

	String getRecommendedReason() {
		return this.recommendedReason;
	}

	UUID getWithdrawnBy() {
		return this.withdrawnBy;
	}

	Instant getWithdrawnAt() {
		return this.withdrawnAt;
	}

	String getWithdrawnReason() {
		return this.withdrawnReason;
	}

}
