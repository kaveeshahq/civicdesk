package com.civicdesk.transfer;

/**
 * The equipment that is being moved right now.
 *
 * @param waitingToLeave asked for, and the item has not left yet
 * @param onTheWay the item left and nobody has said that it arrived
 */
public record TransferSummary(long waitingToLeave, long onTheWay) {
}
