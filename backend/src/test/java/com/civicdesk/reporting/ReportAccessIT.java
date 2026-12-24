package com.civicdesk.reporting;

import com.civicdesk.TestInstitutions.JoinedMember;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who gets which report, and how much of the institution the overview shows each of them. */
class ReportAccessIT extends ReportScenario {

	private static final String[] ALL = { "overview", "cases", "repair-turnaround", "breakdowns", "workload", "assets",
			"maintenance" };

	private static final String[] ABOUT_CASES = { "cases", "repair-turnaround", "breakdowns", "workload" };

	@Test
	void thePermissionComesWithEveryRoleButOrdinaryStaff() throws Exception {
		for (JoinedMember member : new JoinedMember[] { this.officer, this.manager, this.keeper }) {
			as(member, get(in("/membership")))
				.andExpect(jsonPath("$.permissions", hasItem("institution.report.view")));
		}
		asAdmin(get(in("/membership"))).andExpect(jsonPath("$.permissions", hasItem("institution.report.view")));
		as(this.staff, get(in("/membership")))
			.andExpect(jsonPath("$.permissions", not(hasItem("institution.report.view"))));
	}

	@Test
	void theAdministratorAndTheItOfficerGetEveryReport() throws Exception {
		for (String report : ALL) {
			asAdmin(get(in("/reports/" + report))).andExpect(status().isOk());
			report(this.officer, report).andExpect(status().isOk());
			report(this.officer, report + ".csv").andExpect(status().isOk());
		}
	}

	@Test
	void ordinaryStaffGetNoReport() throws Exception {
		for (String report : ALL) {
			report(this.staff, report).andExpect(status().isForbidden());
			report(this.staff, report + ".csv").andExpect(status().isForbidden());
		}
	}

	@Test
	void theAssetManagerGetsTheReportsAboutTheRegisterAndNoneAboutCases() throws Exception {
		report(this.keeper, "assets").andExpect(status().isOk());
		report(this.keeper, "maintenance").andExpect(status().isOk());
		for (String report : ABOUT_CASES) {
			report(this.keeper, report).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("report.not-allowed"));
			report(this.keeper, report + ".csv").andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("report.not-allowed"));
		}
	}

	@Test
	void aDepartmentManagerPlacedInNoDepartmentHasNothingToBeShown() throws Exception {
		JoinedMember nowhere = join(this.a, "Dilani Herath", "DEPARTMENT_MANAGER", null);

		for (String report : new String[] { "cases", "repair-turnaround", "breakdowns", "assets" }) {
			report(nowhere, report).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("report.not-allowed"));
		}
		report(nowhere, "overview").andExpect(status().isOk())
			.andExpect(jsonPath("$.cases").value(nullValue()))
			.andExpect(jsonPath("$.assets").value(nullValue()))
			.andExpect(jsonPath("$.procurement").value(nullValue()))
			.andExpect(jsonPath("$.incidents.current").value(0));
	}

	@Test
	void nobodyFromOutsideTheInstitutionGetsAReport() throws Exception {
		for (String report : ALL) {
			as(this.b.administrator().session(), get(in("/reports/" + report))).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("institution.not-found"));
			as(platformAdministrator(), get(in("/reports/" + report))).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("institution.platform-administrator-not-allowed"));
			this.mockMvc.perform(get(in("/reports/" + report))).andExpect(status().isUnauthorized());
		}
	}

	// --- the overview ------------------------------------------------------------------------

	/**
	 * Administration: an open case nobody has, one being worked on, a laptop. Finance: a case
	 * and a laptop under repair. And things that belong to no department: a transfer waiting
	 * to leave, a major incident, a procurement request waiting for its decision.
	 */
	private void aBusyInstitution() throws Exception {
		request("SOFTWARE");
		assign(request("NETWORK"), this.officer.membershipId());
		reported(this.officer.session(), "SERVICE_REQUEST", "PRINTER", this.finance, null);
		giveToDepartment(asset("LAPTOP", this.headOffice, "250000.00", TODAY.plusDays(10)), this.administration);
		String theirs = asset("LAPTOP", this.headOffice, "150000.00", TODAY.plusDays(300));
		giveToDepartment(theirs, this.finance);
		as(this.keeper, org.springframework.test.web.servlet.request.MockMvcRequestBuilders
			.put(in("/assets/" + theirs + "/status"))
			.content("{\"status\": \"UNDER_REPAIR\"}")).andExpect(status().isOk());
		as(this.officer, post(in("/transfers")).content("""
				{"itemDescription": "Dell monitor", "reason": "To the vendor", "from": {"locationId": "%s"},
				 "to": {"place": "Vendor workshop, Colombo"}}
				""".formatted(this.headOffice))).andExpect(status().isCreated());
		as(this.officer, post(in("/incidents")).content("""
				{"title": "Internet is down", "description": "No connection.", "category": "INTERNET",
				 "severity": "CRITICAL", "major": true}
				""")).andExpect(status().isCreated());
		String request = in("/procurement-requests/") + id(as(this.officer, post(in("/procurement-requests")).content("""
				{"kind": "EQUIPMENT", "title": "Printer for Finance", "justification": "The old one failed.",
				 "departmentId": "%s",
				 "items": [{"description": "A4 laser printer", "quantity": 1, "estimatedUnitPrice": 25000}]}
				""".formatted(this.finance))));
		as(this.officer, post(request + "/status").content("{\"status\": \"SUBMITTED\"}")).andExpect(status().isOk());
	}

	@Test
	void theOverviewShowsTheWholeInstitutionToThoseWhoSeeAllOfIt() throws Exception {
		aBusyInstitution();

		report(this.officer, "overview").andExpect(status().isOk())
			.andExpect(jsonPath("$.asOf").exists())
			.andExpect(jsonPath("$.cases.department").value(nullValue()))
			.andExpect(jsonPath("$.cases.open").value(3))
			.andExpect(jsonPath("$.cases.unassigned").value(2))
			.andExpect(jsonPath("$.cases.awaitingApproval").value(0))
			.andExpect(jsonPath("$.assets.inRegister").value(2))
			.andExpect(jsonPath("$.assets.underRepair").value(1))
			.andExpect(jsonPath("$.assets.warrantyEndingSoon").value(1))
			.andExpect(jsonPath("$.transfers.waitingToLeave").value(1))
			.andExpect(jsonPath("$.transfers.onTheWay").value(0))
			.andExpect(jsonPath("$.incidents.current").value(1))
			.andExpect(jsonPath("$.incidents.major").value(1))
			.andExpect(jsonPath("$.procurement.department").value(nullValue()))
			.andExpect(jsonPath("$.procurement.awaitingDecision").value(1))
			.andExpect(jsonPath("$.procurement.awaitingOrder").value(0))
			.andExpect(jsonPath("$.procurement.awaitingDelivery").value(0));
	}

	@Test
	void theOverviewShowsADepartmentManagerTheirDepartmentAndLeavesOutWhatTheyDoNotSee() throws Exception {
		aBusyInstitution();

		report(this.manager, "overview").andExpect(status().isOk())
			.andExpect(jsonPath("$.cases.department.name").value("Administration"))
			.andExpect(jsonPath("$.cases.open").value(2))
			.andExpect(jsonPath("$.cases.unassigned").value(1))
			.andExpect(jsonPath("$.assets.department.name").value("Administration"))
			.andExpect(jsonPath("$.assets.inRegister").value(1))
			.andExpect(jsonPath("$.assets.underRepair").value(0))
			// Warranties are not shown to them on the asset, so not here either.
			.andExpect(jsonPath("$.assets.warrantyEndingSoon").value(nullValue()))
			// They do not see transfers at all.
			.andExpect(jsonPath("$.transfers").value(nullValue()))
			// What is disrupted is shown to every member.
			.andExpect(jsonPath("$.incidents.current").value(1))
			// The request is for Finance, not for them.
			.andExpect(jsonPath("$.procurement.department.name").value("Administration"))
			.andExpect(jsonPath("$.procurement.awaitingDecision").value(0));
	}

	@Test
	void theOverviewShowsTheAssetManagerTheRegisterAndProcurementButNoCases() throws Exception {
		aBusyInstitution();

		report(this.keeper, "overview").andExpect(status().isOk())
			.andExpect(jsonPath("$.cases").value(nullValue()))
			.andExpect(jsonPath("$.transfers").value(nullValue()))
			.andExpect(jsonPath("$.assets.department").value(nullValue()))
			.andExpect(jsonPath("$.assets.inRegister").value(2))
			.andExpect(jsonPath("$.assets.warrantyEndingSoon").value(1))
			.andExpect(jsonPath("$.incidents.current").value(1))
			.andExpect(jsonPath("$.procurement.awaitingDecision").value(1));
	}

	@Test
	void theOverviewOfAnotherInstitutionIsItsOwn() throws Exception {
		aBusyInstitution();

		as(this.b.administrator().session(), get(base(this.b) + "/reports/overview")).andExpect(status().isOk())
			.andExpect(jsonPath("$.cases.open").value(0))
			.andExpect(jsonPath("$.assets.inRegister").value(0))
			.andExpect(jsonPath("$.transfers.waitingToLeave").value(0))
			.andExpect(jsonPath("$.incidents.current").value(0))
			.andExpect(jsonPath("$.procurement.awaitingDecision").value(0));
	}

}
