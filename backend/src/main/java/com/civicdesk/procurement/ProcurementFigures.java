package com.civicdesk.procurement;

import java.util.UUID;

/**
 * Numbers about the procurement requests of the current institution, for reports.
 *
 * <p>Nothing here asks who is reading. Whoever uses it decides which requests the reader may
 * count: a reader who sees only the requests made for their department must be given that
 * department.
 */
public interface ProcurementFigures {

	/** @param departmentId the department the requests are for; {@code null} for any */
	ProcurementSummary summary(UUID departmentId);

}
