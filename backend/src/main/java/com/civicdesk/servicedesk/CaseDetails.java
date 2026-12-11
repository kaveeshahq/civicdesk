package com.civicdesk.servicedesk;

import java.util.UUID;

/**
 * What a person fills in when reporting a case or correcting one. Text is trimmed and
 * optional values that arrive blank are stored as absent.
 *
 * @param equipmentDescription the equipment concerned, in words
 * @param equipmentIdentifier its serial or inventory number, if known
 * @param departmentId the department the case belongs to, or {@code null}
 * @param locationId where the problem is, or {@code null}
 */
record CaseDetails(CaseCategory category, CasePriority priority, String title, String description,
		String equipmentDescription, String equipmentIdentifier, UUID departmentId, UUID locationId) {

	CaseDetails {
		title = (title != null) ? title.strip() : null;
		description = (description != null) ? description.strip() : null;
		equipmentDescription = blankToNull(equipmentDescription);
		equipmentIdentifier = blankToNull(equipmentIdentifier);
	}

	private static String blankToNull(String value) {
		return (value == null || value.isBlank()) ? null : value.strip();
	}

}
