package com.civicdesk.servicedesk;

import java.util.UUID;

/**
 * How many cases share the same stage, kind, category, priority, department, location and
 * assignee. A report adds these up along whichever of them it is about.
 *
 * @param status the stage, as the API names it
 * @param departmentId empty for cases of no department
 * @param locationId empty for cases at no location
 * @param assignedTo the membership of whoever works on them; empty while nobody does
 */
public record CaseTally(String status, String type, String category, String priority, UUID departmentId,
		UUID locationId, UUID assignedTo, long count) {
}
