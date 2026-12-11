package com.civicdesk.servicedesk;

import java.util.Set;
import java.util.UUID;

import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CaseVisibilityTest {

	private static final UUID INSTITUTION = UUID.randomUUID();

	private static final UUID IT_DEPARTMENT = UUID.randomUUID();

	private static final UUID FINANCE_DEPARTMENT = UUID.randomUUID();

	private static final UUID REPORTER = UUID.randomUUID();

	private static InstitutionAccess member(UUID membershipId, UUID departmentId, String... permissions) {
		return new InstitutionAccess(INSTITUTION, membershipId, departmentId, null, Set.of(), Set.of(permissions));
	}

	private static ServiceCase caseIn(UUID departmentId) {
		return ServiceCase.report("IT-2026-0001", CaseType.SERVICE_REQUEST, new CaseDetails(CaseCategory.SOFTWARE,
				CasePriority.NORMAL, "Install office suite", "Please install it.", null, null, departmentId, null),
				REPORTER);
	}

	@Test
	void thePersonWhoReportedACaseSeesIt() {
		assertThat(CaseVisibility.canSee(member(REPORTER, null, Authorities.INSTITUTION_CASE_REPORT),
				caseIn(IT_DEPARTMENT)))
			.isTrue();
	}

	@Test
	void anotherMemberOfStaffDoesNot() {
		InstitutionAccess colleague = member(UUID.randomUUID(), IT_DEPARTMENT, Authorities.INSTITUTION_CASE_REPORT);

		// Not even when they sit in the same department: being a colleague is not enough.
		assertThat(CaseVisibility.canSee(colleague, caseIn(IT_DEPARTMENT))).isFalse();
	}

	@Test
	void itStaffSeeEveryCase() {
		InstitutionAccess officer = member(UUID.randomUUID(), null, Authorities.INSTITUTION_CASE_VIEW_ALL);

		assertThat(CaseVisibility.canSee(officer, caseIn(IT_DEPARTMENT))).isTrue();
		assertThat(CaseVisibility.canSee(officer, caseIn(null))).isTrue();
	}

	@Test
	void aDepartmentManagerSeesTheirOwnDepartmentsCasesOnly() {
		InstitutionAccess manager = member(UUID.randomUUID(), IT_DEPARTMENT,
				Authorities.INSTITUTION_CASE_VIEW_DEPARTMENT);

		assertThat(CaseVisibility.canSee(manager, caseIn(IT_DEPARTMENT))).isTrue();
		assertThat(CaseVisibility.canSee(manager, caseIn(FINANCE_DEPARTMENT))).isFalse();
		assertThat(CaseVisibility.canSee(manager, caseIn(null))).isFalse();
	}

	/** A manager who has not been placed in a department manages none, not "the cases with no department". */
	@Test
	void aDepartmentManagerWithoutADepartmentSeesNoDepartmentsCases() {
		InstitutionAccess unplaced = member(UUID.randomUUID(), null, Authorities.INSTITUTION_CASE_VIEW_DEPARTMENT);

		assertThat(CaseVisibility.canSee(unplaced, caseIn(null))).isFalse();
		assertThat(CaseVisibility.canSee(unplaced, caseIn(IT_DEPARTMENT))).isFalse();
	}

	// --- the case itself --------------------------------------------------------------------

	@Test
	void aNewCaseStartsAsReportedWithTidyText() {
		ServiceCase reported = ServiceCase.report("IT-2026-0042", CaseType.EQUIPMENT_REPAIR,
				new CaseDetails(CaseCategory.COMPUTER, CasePriority.HIGH, "  Desktop will not start ",
						" No power light. ", "  Dell OptiPlex ", "   ", null, null),
				REPORTER);

		assertThat(reported.getStatus()).isEqualTo(CaseStatus.REPORTED);
		assertThat(reported.getCaseNumber()).isEqualTo("IT-2026-0042");
		assertThat(reported.getTitle()).isEqualTo("Desktop will not start");
		assertThat(reported.getDescription()).isEqualTo("No power light.");
		assertThat(reported.getEquipmentDescription()).isEqualTo("Dell OptiPlex");
		assertThat(reported.getEquipmentIdentifier()).isNull();
		assertThat(reported.getAssignedTo()).isNull();
	}

	@Test
	void caseNumbersArePaddedToFourDigitsAndKeepGrowingBeyondThat() {
		assertThat(CaseNumbers.format(2026, 1)).isEqualTo("IT-2026-0001");
		assertThat(CaseNumbers.format(2026, 42)).isEqualTo("IT-2026-0042");
		assertThat(CaseNumbers.format(2027, 12345)).isEqualTo("IT-2027-12345");
	}

	@Test
	void onlyClosedAndCancelledAreFinal() {
		for (CaseStatus status : CaseStatus.values()) {
			assertThat(status.isFinal()).as("%s", status)
				.isEqualTo(status == CaseStatus.CLOSED || status == CaseStatus.CANCELLED);
		}
	}

}
