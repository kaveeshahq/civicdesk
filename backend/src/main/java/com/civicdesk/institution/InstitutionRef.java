package com.civicdesk.institution;

import java.util.UUID;

/** The few facts about an institution that other modules are allowed to see. */
public record InstitutionRef(UUID id, String code, String name, InstitutionStatus status) {
}
