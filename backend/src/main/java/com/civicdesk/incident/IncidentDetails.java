package com.civicdesk.incident;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * What an incident says about the disruption.
 *
 * @param major whether those in charge must be told about it, whatever its severity
 * @param startedAt when the disruption began; {@code null} for "now" on a new incident
 * @param locationIds the locations it affects; empty when it is not tied to any
 * @param assetId the asset at fault, if one is known
 */
record IncidentDetails(String title, String description, IncidentCategory category, IncidentSeverity severity,
		boolean major, Instant startedAt, Set<UUID> locationIds, UUID assetId) {

	IncidentDetails {
		locationIds = (locationIds != null) ? Set.copyOf(locationIds) : Set.of();
	}

}
