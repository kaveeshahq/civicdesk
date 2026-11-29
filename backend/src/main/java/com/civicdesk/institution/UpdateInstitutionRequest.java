package com.civicdesk.institution;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Replaces an institution's editable details. Status is not part of this request: it changes
 * only through the dedicated activate, suspend, reinstate and deactivate actions.
 *
 * @param version the version the client last read; the update is refused if the institution
 * has been changed since
 */
record UpdateInstitutionRequest(
		@NotNull @Pattern(regexp = InstitutionCode.REGEX, message = InstitutionCode.RULE) String code,
		@NotBlank @Size(max = 200) String name, @Size(max = 200) String nameSi, @Size(max = 200) String nameTa,
		@NotNull InstitutionType type, @Email @Size(max = 254) String contactEmail,
		@Size(max = 30) String contactPhone, @Size(max = 500) String address, @NotNull Long version) {

	UpdateInstitutionRequest {
		code = InstitutionCode.normalize(code);
	}

	InstitutionDetails details() {
		return new InstitutionDetails(this.name, this.nameSi, this.nameTa, this.type, this.contactEmail,
				this.contactPhone, this.address);
	}

}
