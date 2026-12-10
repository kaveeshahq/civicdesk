package com.civicdesk.identity;

import java.util.UUID;

/**
 * The few facts about an account that other modules are allowed to see. The password hash is
 * never among them; only whether a password has been set.
 */
public record UserRef(UUID id, String email, String displayName, boolean hasPassword, boolean enabled) {
}
