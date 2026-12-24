package com.civicdesk.procurement;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * One line of what a request asks for: what, how many, and what one is thought to cost.
 *
 * <p>A line taken off a draft is marked as removed, not deleted.
 */
@Entity
@Table(name = "procurement_item")
class ProcurementItem extends InstitutionScopedEntity {

	/** How many lines a request can have. */
	static final int MAX_PER_REQUEST = 50;

	@Column(name = "request_id", updatable = false, nullable = false)
	private UUID requestId;

	@Column(name = "line_number", updatable = false, nullable = false)
	private int lineNumber;

	@Column(name = "description", nullable = false, length = 500)
	private String description;

	@Column(name = "quantity", nullable = false)
	private int quantity;

	@Column(name = "estimated_unit_price", nullable = false, precision = 14, scale = 2)
	private BigDecimal estimatedUnitPrice;

	@Column(name = "removed_by")
	private UUID removedBy;

	@Column(name = "removed_at")
	private Instant removedAt;

	protected ProcurementItem() {
	}

	/** @param lineNumber where the line stands on the request, from 1 */
	static ProcurementItem of(UUID requestId, int lineNumber, ItemLine line) {
		if (requestId == null || lineNumber < 1) {
			throw new IllegalArgumentException("A line belongs to a request and has its place on it.");
		}
		ProcurementItem item = new ProcurementItem();
		item.requestId = requestId;
		item.lineNumber = lineNumber;
		item.say(line);
		return item;
	}

	/** Whether the line already says exactly this. */
	boolean says(ItemLine line) {
		return this.description.equals(line.description()) && this.quantity == line.quantity()
				&& this.estimatedUnitPrice.compareTo(line.estimatedUnitPrice()) == 0;
	}

	void say(ItemLine line) {
		this.description = line.description();
		this.quantity = line.quantity();
		this.estimatedUnitPrice = line.estimatedUnitPrice();
	}

	/** @param by the membership of whoever took the line off */
	void remove(UUID by, Instant now) {
		this.removedBy = by;
		this.removedAt = now;
	}

	/** What the whole line is thought to cost. */
	BigDecimal total() {
		return this.estimatedUnitPrice.multiply(BigDecimal.valueOf(this.quantity));
	}

	UUID getRequestId() {
		return this.requestId;
	}

	int getLineNumber() {
		return this.lineNumber;
	}

	String getDescription() {
		return this.description;
	}

	int getQuantity() {
		return this.quantity;
	}

	BigDecimal getEstimatedUnitPrice() {
		return this.estimatedUnitPrice;
	}

}
