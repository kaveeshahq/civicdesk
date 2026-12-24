package com.civicdesk.asset;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * How many pieces of maintenance work share the same kind, and were done on assets of the same
 * category, department and location, and what they cost. Records that were withdrawn are never
 * counted.
 *
 * @param departmentId the department the asset is given out to now; empty if to none
 * @param locationId where the asset is kept now
 * @param withCost how many of the records say what the work cost
 * @param cost what those cost together
 */
public record MaintenanceTally(String kind, String kindLabel, String category, String categoryLabel,
		UUID departmentId, UUID locationId, long count, long withCost, BigDecimal cost) {
}
