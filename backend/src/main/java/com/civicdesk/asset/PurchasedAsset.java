package com.civicdesk.asset;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A piece of equipment that was bought and has arrived, as another module hands it to the
 * register to be entered.
 *
 * @param description the make and model, in words
 * @param inventoryNumber the number in the institution's own inventory book, if it has one yet
 * @param serialNumber the manufacturer's serial number
 * @param purchasedOn the day it arrived
 * @param supplier who it was bought from
 * @param purchaseCost what this one piece cost, in rupees
 * @param purchaseReference the order it was bought under
 * @param warrantyUntil the last day of its warranty
 * @param notes anything else worth knowing about it
 * @param locationId where it is kept to begin with; a location of this institution still in
 * use
 * @param boughtUnder what it was bought under, as people quote it, for the asset's history
 */
public record PurchasedAsset(AssetCategory category, String description, String inventoryNumber, String serialNumber,
		LocalDate purchasedOn, String supplier, BigDecimal purchaseCost, String purchaseReference,
		LocalDate warrantyUntil, String notes, UUID locationId, String boughtUnder) {
}
