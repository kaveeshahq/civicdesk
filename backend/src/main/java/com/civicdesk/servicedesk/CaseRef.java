package com.civicdesk.servicedesk;

import java.util.UUID;

/**
 * The few facts about a case that other modules are allowed to see.
 *
 * @param caseNumber what people quote, such as {@code IT-2026-0042}
 * @param status the stage the case is at, by name
 */
public record CaseRef(UUID id, String caseNumber, String title, String status) {
}
