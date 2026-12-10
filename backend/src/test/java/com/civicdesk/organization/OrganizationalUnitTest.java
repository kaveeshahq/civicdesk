package com.civicdesk.organization;

import com.civicdesk.shared.error.ConflictException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrganizationalUnitTest {

	private static Department department() {
		return Department.create("IT", "Information Technology", null, null);
	}

	// --- codes ------------------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = { "IT", "HR", "A1", "FINANCE", "CENTRE-POLONNARUWA", "A-B-C", "ABCDEFGHIJKLMNOPQRST" })
	void acceptsWellFormedCodes(String code) {
		assertThat(UnitCode.isValid(code)).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "A", "it", "1T", "-IT", "IT-", "I--T", "I T", "I_T", "ABCDEFGHIJKLMNOPQRSTU" })
	void rejectsMalformedCodes(String code) {
		assertThat(UnitCode.isValid(code)).isFalse();
	}

	@Test
	void codeIsStoredTrimmedAndInUpperCase() {
		assertThat(Department.create("  centre-polonnaruwa ", "Polonnaruwa", null, null).getCode())
			.isEqualTo("CENTRE-POLONNARUWA");
	}

	@Test
	void anInvalidCodeIsRefusedEvenIfRequestValidationWasSkipped() {
		assertThatIllegalArgumentException().isThrownBy(() -> Department.create("I--T", "Broken", null, null));
	}

	// --- details ----------------------------------------------------------------------------

	@Test
	void aNewUnitIsActive() {
		assertThat(department().isActive()).isTrue();
	}

	@Test
	void namesAreTrimmedAndBlankOptionalValuesBecomeAbsent() {
		Location location = Location.create("HQ", "  Head Office ", "  ", " தலைமை அலுவலகம் ", LocationType.HEAD_OFFICE,
				" 12 Main Street ", "", null);

		assertThat(location.getName()).isEqualTo("Head Office");
		assertThat(location.getNameSi()).isNull();
		assertThat(location.getNameTa()).isEqualTo("தலைமை அலுவலகம்");
		assertThat(location.getAddress()).isEqualTo("12 Main Street");
		assertThat(location.getDistrict()).isNull();
		assertThat(location.getContactPhone()).isNull();
		assertThat(location.getType()).isEqualTo(LocationType.HEAD_OFFICE);
	}

	@Test
	void detailsCanBeChanged() {
		Location location = Location.create("HQ", "Head Office", null, null, LocationType.HEAD_OFFICE, null, null,
				null);

		location.update("pol", "Polonnaruwa Centre", null, null, LocationType.CENTRE, null, "Polonnaruwa", null);

		assertThat(location.getCode()).isEqualTo("POL");
		assertThat(location.getName()).isEqualTo("Polonnaruwa Centre");
		assertThat(location.getType()).isEqualTo(LocationType.CENTRE);
		assertThat(location.getDistrict()).isEqualTo("Polonnaruwa");
	}

	// --- in use or not ----------------------------------------------------------------------

	@Test
	void aUnitCanBeDeactivatedAndBroughtBack() {
		Department department = department();

		department.deactivate();
		assertThat(department.isActive()).isFalse();

		department.reactivate();
		assertThat(department.isActive()).isTrue();
	}

	@Test
	void deactivatingOrReactivatingTwiceIsRefusedWithACodeNamingTheKindOfUnit() {
		Department department = department();
		assertThatThrownBy(department::reactivate).isInstanceOfSatisfying(ConflictException.class,
				(ex) -> assertThat(ex.code()).isEqualTo("department.already-active"));

		Location location = Location.create("HQ", "Head Office", null, null, LocationType.HEAD_OFFICE, null, null,
				null);
		location.deactivate();
		assertThatThrownBy(location::deactivate).isInstanceOfSatisfying(ConflictException.class,
				(ex) -> assertThat(ex.code()).isEqualTo("location.already-inactive"));
	}

}
