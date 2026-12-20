package com.civicdesk.asset;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import com.civicdesk.shared.security.InstitutionAccess;

/**
 * What other modules may ask about the asset register of the current institution. An asset of
 * another institution is simply not found.
 */
public interface AssetDirectory {

	/**
	 * The asset, for a member who wants to name it on a new record such as a case or a
	 * transfer. Those who see the register may name any asset. Everyone else may name what they
	 * hold themselves, and a Department Manager what their department has. An asset the member
	 * may not know of is reported exactly like one that does not exist.
	 * @throws com.civicdesk.shared.error.NotFoundException if there is no such asset for them
	 * @throws com.civicdesk.shared.error.ConflictException if the asset has left the
	 * institution or its entry was made by mistake
	 */
	AssetRef requireUsable(UUID assetId, InstitutionAccess access);

	/**
	 * Looks up several assets at once, whoever is asking. Ids that are not found are left out
	 * of the result. For callers that have already established the reader may know of them.
	 */
	Map<UUID, AssetRef> findByIds(Collection<UUID> assetIds);

}
