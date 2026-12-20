package com.civicdesk.asset;

import java.util.UUID;

/**
 * A case, as far as the asset register needs to know it: enough to say under which case a
 * piece of work was done.
 *
 * @param caseNumber what people quote, such as {@code IT-2026-0042}
 */
public record AssetCase(UUID id, String caseNumber, String title) {
}
