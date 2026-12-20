package com.civicdesk.asset;

import java.util.UUID;

/**
 * The few facts about an asset that other modules are allowed to see.
 *
 * @param assetNumber what CivicDesk calls it, such as {@code AST-0042}
 * @param description the make and model, in words, as the register says now
 * @param identifier the number to quote for it: the one in the inventory book, or the serial
 * number for a piece that is not in the book yet; absent when the register has neither
 * @param open whether it can still be named on new records: not once it has left the
 * institution, and not an entry made by mistake
 */
public record AssetRef(UUID id, String assetNumber, String description, String identifier, boolean open) {
}
