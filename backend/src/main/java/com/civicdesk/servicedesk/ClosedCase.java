package com.civicdesk.servicedesk;

import java.time.Instant;
import java.util.UUID;

/**
 * A case that was closed, with what a report needs to say how long it took.
 *
 * @param repair whether it was an equipment repair
 * @param assignedTo the membership of whoever worked on it when it was closed, if anyone
 */
public record ClosedCase(boolean repair, String type, String category, String priority, UUID departmentId,
		UUID locationId, UUID assignedTo, Instant reportedAt, Instant closedAt) {
}
