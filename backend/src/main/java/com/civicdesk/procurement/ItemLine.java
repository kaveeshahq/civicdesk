package com.civicdesk.procurement;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * One line of what a request asks for.
 *
 * @param description what is wanted
 * @param quantity how many
 * @param estimatedUnitPrice what one is thought to cost, in rupees
 */
record ItemLine(String description, int quantity, BigDecimal estimatedUnitPrice) {

	ItemLine {
		String what = (description == null || description.isBlank()) ? null : description.strip();
		if (what == null || quantity < 1 || estimatedUnitPrice == null || estimatedUnitPrice.signum() < 0) {
			throw new IllegalArgumentException(
					"A line says what is wanted, how many (at least one) and what one is thought to cost.");
		}
		description = what;
		estimatedUnitPrice = estimatedUnitPrice.setScale(2, RoundingMode.HALF_UP);
	}

	/** What the whole line is thought to cost. */
	BigDecimal total() {
		return this.estimatedUnitPrice.multiply(BigDecimal.valueOf(this.quantity));
	}

}
