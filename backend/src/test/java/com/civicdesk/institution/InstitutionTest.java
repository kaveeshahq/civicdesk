package com.civicdesk.institution;

import com.civicdesk.shared.error.ConflictException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InstitutionTest {

	private static InstitutionDetails details(String name) {
		return new InstitutionDetails(name, null, null, InstitutionType.STATUTORY_BODY, null, null, null);
	}

	private static Institution pending() {
		return Institution.create("BOR", details("Bureau of Rehabilitation"));
	}

	private static Institution inStatus(InstitutionStatus... path) {
		Institution institution = pending();
		for (InstitutionStatus step : path) {
			institution.transitionTo(step);
		}
		return institution;
	}

	@Test
	void newInstitutionStartsPending() {
		Institution institution = pending();

		assertThat(institution.getStatus()).isEqualTo(InstitutionStatus.PENDING);
		assertThat(institution.getCode()).isEqualTo("BOR");
		assertThat(institution.getName()).isEqualTo("Bureau of Rehabilitation");
	}

	@Test
	void codeIsStoredInItsNormalisedForm() {
		assertThat(Institution.create("  ds-polonnaruwa ", details("District Secretariat")).getCode())
			.isEqualTo("DS-POLONNARUWA");
	}

	@Test
	void anInvalidCodeIsRefusedEvenIfRequestValidationWasSkipped() {
		assertThatIllegalArgumentException().isThrownBy(() -> Institution.create("A--B", details("Broken")));
	}

	@Test
	void detailsAreTrimmedAndBlankOptionalValuesBecomeAbsent() {
		Institution institution = Institution.create("BOR", new InstitutionDetails("  Bureau of Rehabilitation  ", "  ",
				" புனர்வாழ்வு பணியகம் ", InstitutionType.STATUTORY_BODY, "", " 011 2 345 678 ", null));

		assertThat(institution.getName()).isEqualTo("Bureau of Rehabilitation");
		assertThat(institution.getNameSi()).isNull();
		assertThat(institution.getNameTa()).isEqualTo("புனர்வாழ்வு பணியகம்");
		assertThat(institution.getContactEmail()).isNull();
		assertThat(institution.getContactPhone()).isEqualTo("011 2 345 678");
	}

	@Test
	void codeCanBeCorrectedWhilePending() {
		Institution institution = pending();

		institution.changeCode("bor-hq");

		assertThat(institution.getCode()).isEqualTo("BOR-HQ");
	}

	@Test
	void codeIsLockedOnceTheInstitutionHasBeenActivated() {
		for (Institution institution : new Institution[] { inStatus(InstitutionStatus.ACTIVE),
				inStatus(InstitutionStatus.ACTIVE, InstitutionStatus.SUSPENDED),
				inStatus(InstitutionStatus.DEACTIVATED) }) {
			assertThatThrownBy(() -> institution.changeCode("NEW"))
				.isInstanceOfSatisfying(ConflictException.class,
						(ex) -> assertThat(ex.code()).isEqualTo("institution.code-locked"));
			assertThat(institution.getCode()).isEqualTo("BOR");
		}
	}

	@Test
	void resubmittingTheSameCodeIsNotAChange() {
		Institution active = inStatus(InstitutionStatus.ACTIVE);

		active.changeCode(" bor ");

		assertThat(active.getCode()).isEqualTo("BOR");
	}

	@Test
	void detailsCanBeEditedUntilDeactivation() {
		Institution suspended = inStatus(InstitutionStatus.ACTIVE, InstitutionStatus.SUSPENDED);
		suspended.updateDetails(details("Renamed"));
		assertThat(suspended.getName()).isEqualTo("Renamed");

		Institution deactivated = inStatus(InstitutionStatus.DEACTIVATED);
		assertThatThrownBy(() -> deactivated.updateDetails(details("Renamed")))
			.isInstanceOfSatisfying(ConflictException.class,
					(ex) -> assertThat(ex.code()).isEqualTo("institution.deactivated"));
		assertThat(deactivated.getName()).isEqualTo("Bureau of Rehabilitation");
	}

	@Test
	void transitionReportsThePreviousStatus() {
		Institution institution = pending();

		assertThat(institution.transitionTo(InstitutionStatus.ACTIVE)).isEqualTo(InstitutionStatus.PENDING);
		assertThat(institution.getStatus()).isEqualTo(InstitutionStatus.ACTIVE);
	}

	@Test
	void aRefusedTransitionLeavesTheStatusUnchanged() {
		Institution institution = pending();

		assertThatThrownBy(() -> institution.transitionTo(InstitutionStatus.SUSPENDED))
			.isInstanceOfSatisfying(ConflictException.class,
					(ex) -> assertThat(ex.code()).isEqualTo("institution.invalid-status-transition"));
		assertThat(institution.getStatus()).isEqualTo(InstitutionStatus.PENDING);
	}

	@Test
	void aDeactivatedInstitutionCanNeverBeBroughtBack() {
		Institution deactivated = inStatus(InstitutionStatus.ACTIVE, InstitutionStatus.DEACTIVATED);

		for (InstitutionStatus target : InstitutionStatus.values()) {
			assertThatThrownBy(() -> deactivated.transitionTo(target)).isInstanceOf(ConflictException.class);
		}
		assertThat(deactivated.getStatus()).isEqualTo(InstitutionStatus.DEACTIVATED);
	}

}
