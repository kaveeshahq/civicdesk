package com.civicdesk.institution;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;

import static org.assertj.core.api.Assertions.assertThat;

class InstitutionCodeTest {

	/** Shared with {@link InstitutionSchemaIT}, which checks that the database agrees. */
	static final String[] VALID = { "BOR", "MOH", "AB", "A1", "DS-POLONNARUWA", "A-B-C", "X9-Y8",
			"ABCDEFGHIJKLMNOPQRST" };

	static final String[] INVALID = { "", "A", "bor", "Bor", "1AB", "-AB", "AB-", "A--B", "A B", "A_B", "A.B", "AB/",
			"ÄB", "ABCDEFGHIJKLMNOPQRSTU" };

	@ParameterizedTest
	@FieldSource("VALID")
	void acceptsWellFormedCodes(String code) {
		assertThat(InstitutionCode.isValid(code)).isTrue();
	}

	@ParameterizedTest
	@FieldSource("INVALID")
	void rejectsMalformedCodes(String code) {
		assertThat(InstitutionCode.isValid(code)).isFalse();
	}

	@Test
	void rejectsNull() {
		assertThat(InstitutionCode.isValid(null)).isFalse();
	}

	@Test
	void normalisingTrimsAndUpperCases() {
		assertThat(InstitutionCode.normalize("  ds-polonnaruwa ")).isEqualTo("DS-POLONNARUWA");
		assertThat(InstitutionCode.normalize("BOR")).isEqualTo("BOR");
		assertThat(InstitutionCode.normalize(null)).isNull();
	}

	@Test
	void normalisingDoesNotRepairAnInvalidCode() {
		assertThat(InstitutionCode.isValid(InstitutionCode.normalize("a--b"))).isFalse();
		assertThat(InstitutionCode.isValid(InstitutionCode.normalize("ds polonnaruwa"))).isFalse();
	}

}
