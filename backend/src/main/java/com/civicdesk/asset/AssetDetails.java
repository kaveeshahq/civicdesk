package com.civicdesk.asset;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What an asset's entry says about the piece of equipment itself. Text is tidied on the way
 * in: surrounding spaces are dropped and empty text counts as absent.
 *
 * @param description the make and model, in words
 * @param inventoryNumber the number in the institution's own inventory book
 * @param serialNumber the manufacturer's serial number
 * @param purchasedOn the day it was bought
 * @param supplier who it was bought from
 * @param purchaseCost what it cost, in rupees
 * @param purchaseReference the order, invoice or goods received note it was bought under
 * @param warrantyUntil the last day of its warranty
 * @param notes anything else worth knowing about it
 */
record AssetDetails(AssetCategory category, String description, String inventoryNumber, String serialNumber,
		LocalDate purchasedOn, String supplier, BigDecimal purchaseCost, String purchaseReference,
		LocalDate warrantyUntil, String notes) {

	AssetDetails {
		description = tidy(description);
		inventoryNumber = tidy(inventoryNumber);
		serialNumber = tidy(serialNumber);
		supplier = tidy(supplier);
		purchaseReference = tidy(purchaseReference);
		notes = tidy(notes);
		if (purchaseCost != null) {
			if (purchaseCost.stripTrailingZeros().scale() > 2) {
				throw new IllegalArgumentException("A cost is given in rupees and cents.");
			}
			// Always rupees and cents, so 185000 and 185000.00 are the same cost.
			purchaseCost = purchaseCost.setScale(2);
		}
	}

	static String tidy(String text) {
		return (text == null || text.isBlank()) ? null : text.strip();
	}

}
