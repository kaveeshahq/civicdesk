package com.civicdesk.procurement;

import java.math.BigDecimal;
import java.util.Locale;

/** Amounts of money, as they read in a sentence. Everything here is in rupees. */
final class Money {

	private Money() {
	}

	/** {@code Rs 12,500.00}. */
	static String rupees(BigDecimal amount) {
		return String.format(Locale.ROOT, "Rs %,.2f", amount);
	}

}
