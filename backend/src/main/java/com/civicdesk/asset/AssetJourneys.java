package com.civicdesk.asset;

import java.util.UUID;

import com.civicdesk.shared.security.InstitutionAccess;

/**
 * Lets the module that records equipment moving tell the register what happened to an asset.
 * It only reports; what becomes of the asset's entry is decided here.
 *
 * <p>Every method must be called inside the transaction that records the journey, so the two
 * can never disagree. An asset that has left the institution for good, or whose entry was made
 * by mistake, is left alone.
 */
public interface AssetJourneys {

	/** The asset has left. Until it arrives it is shown as on its way. */
	void dispatched(UUID assetId, AssetJourney journey, InstitutionAccess access);

	/**
	 * The asset has arrived. At one of the institution's locations, that location is where it
	 * is kept from now on. At an outside place, it is shown as being there.
	 */
	void received(UUID assetId, AssetJourney journey, InstitutionAccess access);

	/**
	 * A journey the asset was said to have set off on turned out to have been entered by
	 * mistake. The asset is no longer shown as away because of it. Where it is kept is left as
	 * it stands, for whoever keeps the register to check.
	 * @param reference what the journey was quoted by
	 */
	void withdrawn(UUID assetId, String reference, InstitutionAccess access);

}
