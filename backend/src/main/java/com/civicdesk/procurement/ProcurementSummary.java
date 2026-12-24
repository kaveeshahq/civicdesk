package com.civicdesk.procurement;

/**
 * The procurement requests that are on their way through.
 *
 * @param awaitingDecision handed in, and waiting for the department's or the final approval
 * @param awaitingOrder approved, and nothing was ordered yet
 * @param awaitingDelivery ordered, and it has not arrived
 */
public record ProcurementSummary(long awaitingDecision, long awaitingOrder, long awaitingDelivery) {
}
