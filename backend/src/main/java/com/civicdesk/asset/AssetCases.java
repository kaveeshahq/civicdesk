package com.civicdesk.asset;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.civicdesk.shared.security.InstitutionAccess;

/**
 * What the asset register needs to ask about cases, so that work done on an asset can say
 * which case it was done under. The register does not know the module that keeps cases; that
 * module answers these questions.
 */
public interface AssetCases {

	/**
	 * The case, if the given member may see it. A case they may not see is reported exactly
	 * like one that does not exist.
	 */
	Optional<AssetCase> findVisibleTo(UUID caseId, InstitutionAccess access);

	/** Looks up several cases at once. Ids that are not found are left out of the result. */
	Map<UUID, AssetCase> findByIds(Collection<UUID> caseIds);

}
