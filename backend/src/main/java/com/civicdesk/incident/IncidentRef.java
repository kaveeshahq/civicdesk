package com.civicdesk.incident;

import java.time.Instant;
import java.util.UUID;

/**
 * The few facts about an incident that other modules are allowed to see.
 *
 * @param incidentNumber what people quote, such as {@code INC-2026-0003}
 * @param status the stage the incident is at, by name
 * @param category the kind of disruption, by name
 * @param startedAt when the disruption began
 */
public record IncidentRef(UUID id, String incidentNumber, String title, String status, String category,
		Instant startedAt) {

	/** Whether the incident was entered by mistake. */
	public boolean withdrawn() {
		return "WITHDRAWN".equals(this.status);
	}

}
