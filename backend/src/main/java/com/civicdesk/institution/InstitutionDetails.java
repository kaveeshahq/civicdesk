package com.civicdesk.institution;

/**
 * The descriptive details of an institution that an administrator can edit freely. Optional
 * values that arrive blank are stored as absent, and text is trimmed, so the database never
 * holds values that differ only by spaces.
 */
record InstitutionDetails(String name, String nameSi, String nameTa, InstitutionType type, String contactEmail,
		String contactPhone, String address) {

	InstitutionDetails {
		name = (name != null) ? name.strip() : null;
		nameSi = blankToNull(nameSi);
		nameTa = blankToNull(nameTa);
		contactEmail = blankToNull(contactEmail);
		contactPhone = blankToNull(contactPhone);
		address = blankToNull(address);
	}

	private static String blankToNull(String value) {
		return (value == null || value.isBlank()) ? null : value.strip();
	}

}
