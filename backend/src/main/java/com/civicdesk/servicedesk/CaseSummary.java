package com.civicdesk.servicedesk;

/**
 * The cases in hand right now, in three numbers.
 *
 * @param open neither closed nor cancelled
 * @param unassigned open, and nobody works on them
 * @param awaitingApproval open, and waiting for somebody to approve or refuse the repair
 */
public record CaseSummary(long open, long unassigned, long awaitingApproval) {
}
