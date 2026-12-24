package com.civicdesk.servicedesk;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.civicdesk.shared.security.InstitutionAccess;

/**
 * What other modules may ask about the cases of the current institution. A case of another
 * institution is simply not found.
 */
public interface CaseDirectory {

	/**
	 * The case, if the given member may see it. A case they may not see is reported exactly
	 * like one that does not exist.
	 */
	Optional<CaseRef> findVisibleTo(UUID caseId, InstitutionAccess access);

	/**
	 * Looks up several cases at once, whoever is asking. Ids that are not found are left out
	 * of the result. For callers that have already established the reader may know of them.
	 */
	Map<UUID, CaseRef> findByIds(Collection<UUID> caseIds);

	/**
	 * The piece of equipment a case is about, if the case describes one. For callers that have
	 * already established the reader may see the case.
	 */
	Optional<CaseEquipment> findEquipment(UUID caseId);

	/**
	 * The membership of whoever works on the case, if somebody does. For telling them what
	 * happens to something that belongs to their case.
	 */
	Optional<UUID> findAssignee(UUID caseId);

	/**
	 * The cases reported at or after the given moment that name an asset, by that asset, oldest
	 * first. Cancelled cases are left out. For callers that have already established the
	 * reader may know of every case.
	 */
	Map<UUID, List<CaseRef>> findNamingAssetsSince(Instant since);

}
