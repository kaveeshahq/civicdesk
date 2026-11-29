package com.civicdesk.institution;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

record CreateInstitutionRequest(
		@NotNull @Pattern(regexp = InstitutionCode.REGEX, message = InstitutionCode.RULE) String code,
		@NotBlank @Size(max = 200) String name, @Size(max = 200) String nameSi, @Size(max = 200) String nameTa,
		@NotNull InstitutionType type, @Email @Size(max = 254) String contactEmail,
		@Size(max = 30) String contactPhone, @Size(max = 500) String address) {

	/** The code is put into its stored form first, so "bor" is accepted and checked as "BOR". */
	CreateInstitutionRequest {
		code = InstitutionCode.normalize(code);
	}

	InstitutionDetails details() {
		return new InstitutionDetails(this.name, this.nameSi, this.nameTa, this.type, this.contactEmail,
				this.contactPhone, this.address);
	}

}
