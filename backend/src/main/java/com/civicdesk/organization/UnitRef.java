package com.civicdesk.organization;

import java.util.UUID;

/**
 * The few facts about a department or location that other modules are allowed to see.
 *
 * @param active whether it is still in use; an inactive one should not be chosen for anything
 * new
 */
public record UnitRef(UUID id, String code, String name, boolean active) {
}
