package com.civicdesk.asset;

import java.time.LocalDate;

/** Whether an asset is still covered by its warranty. Worked out from the date; never stored. */
enum WarrantyState {

	/** Nobody wrote down when the warranty ends. */
	NOT_RECORDED,

	UNDER_WARRANTY,

	EXPIRED;

	/**
	 * @param warrantyUntil the last day of the warranty, if known
	 * @param today the current date where the institution is
	 */
	static WarrantyState on(LocalDate warrantyUntil, LocalDate today) {
		if (warrantyUntil == null) {
			return NOT_RECORDED;
		}
		// The warranty still holds on its last day.
		return warrantyUntil.isBefore(today) ? EXPIRED : UNDER_WARRANTY;
	}

}
