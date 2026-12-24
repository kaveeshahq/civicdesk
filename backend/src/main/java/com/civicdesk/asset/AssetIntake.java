package com.civicdesk.asset;

import com.civicdesk.shared.security.InstitutionAccess;

/**
 * Lets another module enter in the register what it saw arrive, without knowing how the
 * register is kept.
 */
public interface AssetIntake {

	/**
	 * Enters a bought piece of equipment in the register, in store and in good condition, and
	 * gives it the next asset number. Its history says what it was bought under. Must be called
	 * inside the transaction that records the purchase.
	 * @throws com.civicdesk.shared.error.ForbiddenException if the member does not keep the
	 * register
	 * @throws com.civicdesk.shared.error.NotFoundException if the location is not one of this
	 * institution
	 * @throws com.civicdesk.shared.error.ConflictException if the inventory number is already
	 * carried by another asset
	 */
	AssetRef registerPurchased(PurchasedAsset purchased, InstitutionAccess access);

}
