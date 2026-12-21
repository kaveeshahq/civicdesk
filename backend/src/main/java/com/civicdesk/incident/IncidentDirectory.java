package com.civicdesk.incident;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What other modules may ask about the incidents of the current institution. An incident of
 * another institution is simply not found.
 *
 * <p>For callers that have already established the reader may know of incidents: nothing here
 * checks who is asking.
 */
public interface IncidentDirectory {

	Optional<IncidentRef> find(UUID incidentId);

	/** Looks up several incidents at once. Ids that are not found are left out of the result. */
	Map<UUID, IncidentRef> findByIds(Collection<UUID> incidentIds);

	/**
	 * The incidents that began at or after the given moment, by the location they affect,
	 * oldest first. Incidents entered by mistake are left out, and so are those tied to no
	 * location. One that affects several locations is listed under each.
	 */
	Map<UUID, List<IncidentRef>> findByAffectedLocationSince(Instant since);

}
