package com.civicdesk.asset;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * How many assets share the same status, category, condition, department and location, and
 * what they cost. A report adds these up along whichever of them it is about. Assets entered
 * by mistake and withdrawn are never counted.
 *
 * @param inRegister whether the institution still has them; {@code false} for disposed ones
 * @param underRepair whether they are away or in hand for repair
 * @param departmentId the department they are given out to now; empty if to none
 * @param locationId where they are kept; empty if nowhere is written down
 * @param withCost how many of them have a purchase cost written down
 * @param purchaseValue what those cost together
 */
public record AssetTally(String status, String statusLabel, boolean inRegister, boolean underRepair, String category,
		String categoryLabel, String condition, String conditionLabel, UUID departmentId, UUID locationId, long count,
		long withCost, BigDecimal purchaseValue) {
}
