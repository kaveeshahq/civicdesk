package com.civicdesk.asset;

/**
 * Where the warranties of the assets in the register stand on a given day.
 *
 * @param expired ended before that day
 * @param endingSoon ends on that day or within the days asked about
 * @param later ends after that
 * @param notRecorded no warranty is written down
 */
public record WarrantyTally(long expired, long endingSoon, long later, long notRecorded) {
}
