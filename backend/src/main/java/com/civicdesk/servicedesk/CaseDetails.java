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
 * @param assetId the asset in the register the case is about, or {@code null} for equipment
 * that is only described in words
 */
record CaseDetails(CaseCategory category, CasePriority priority, String title, String description,
		String equipmentDescription, String equipmentIdentifier, UUID departmentId, UUID locationId, UUID assetId) {

	CaseDetails {
		title = (title != null) ? title.strip() : null;
		description = (description != null) ? description.strip() : null;
		equipmentDescription = blankToNull(equipmentDescription);
		equipmentIdentifier = blankToNull(equipmentIdentifier);
	}

	/** A case about equipment that is described in words, or about none. */
	CaseDetails(CaseCategory category, CasePriority priority, String title, String description,
			String equipmentDescription, String equipmentIdentifier, UUID departmentId, UUID locationId) {
		this(category, priority, title, description, equipmentDescription, equipmentIdentifier, departmentId,
				locationId, null);
	}

	/** The same details, about the given piece of equipment. */
	CaseDetails about(String equipmentDescription, String equipmentIdentifier, UUID assetId) {
		return new CaseDetails(this.category, this.priority, this.title, this.description, equipmentDescription,
				equipmentIdentifier, this.departmentId, this.locationId, assetId);
	}

	/** The same details, filed under the given department and location. */
	CaseDetails filedUnder(UUID departmentId, UUID locationId) {
		return new CaseDetails(this.category, this.priority, this.title, this.description,
				this.equipmentDescription, this.equipmentIdentifier, departmentId, locationId, this.assetId);
	}

	private static String blankToNull(String value) {
		return (value == null || value.isBlank()) ? null : value.strip();
	}

}
