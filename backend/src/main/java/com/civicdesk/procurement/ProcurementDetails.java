package com.civicdesk.procurement;

import java.time.LocalDate;
import java.util.UUID;

/**
 * What a procurement request says of itself, apart from its lines.
 *
 * @param justification why it is needed
 * @param departmentId the department it is for
 * @param neededBy the day it is needed by, if there is one
 * @param caseId the case it came from, if any
 * @param assetId the asset being repaired or replaced, if any
 */
record ProcurementDetails(ProcurementKind kind, String title, String justification, UUID departmentId,
		LocalDate neededBy, UUID caseId, UUID assetId) {
}
