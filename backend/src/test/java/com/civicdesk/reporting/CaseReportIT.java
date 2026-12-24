package com.civicdesk.reporting;

import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.JoinedMember;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The reports about cases count the right cases, for the right reader, in the right period. */
class CaseReportIT extends ReportScenario {

	// --- pending and completed ---------------------------------------------------------------

	@Test
	void casesAreCountedByWhatTheyAreAndWhereTheyBelong() throws Exception {
		// Administration: one waiting, one being worked on, one repair done, one cancelled.
		reported(this.staff.session(), "SERVICE_REQUEST", "SOFTWARE", null, this.headOffice);
		move(this.officer.session(), request("NETWORK"), "IN_PROGRESS", null);
		closeRepair(repair("PRINTER"));
		cancel(request("OTHER"));
		// Finance, at the Galle Centre: one done.
		closeRequest(reported(this.officer.session(), "SERVICE_REQUEST", "SOFTWARE", this.finance, this.galle));
		// No department at all: the administrator's own, and urgent.
		asAdmin(post(in("/cases")).content("""
				{"type": "SERVICE_REQUEST", "category": "COMPUTER", "priority": "URGENT", "title": "Laptop is dead",
				 "description": "It does not start."}
				""")).andExpect(status().isCreated());

		report(this.officer, "cases").andExpect(status().isOk())
			.andExpect(jsonPath("$.period.from").value(TODAY.minusDays(29).toString()))
			.andExpect(jsonPath("$.period.to").value(TODAY.toString()))
			.andExpect(jsonPath("$.scope.department").value(nullValue()))
			.andExpect(jsonPath("$.scope.location").value(nullValue()))
			.andExpect(jsonPath("$.totals.opened").value(6))
			.andExpect(jsonPath("$.totals.closed").value(2))
			.andExpect(jsonPath("$.totals.openNow").value(3))
			// The open ones by stage, the most first.
			.andExpect(jsonPath("$.byStatus[*].key", contains("REPORTED", "IN_PROGRESS")))
			.andExpect(jsonPath("$.byStatus[*].name", contains("Reported", "In progress")))
			.andExpect(jsonPath("$.byStatus[*].count", contains(2, 1)))
			.andExpect(jsonPath("$.byType[*].key", contains("SERVICE_REQUEST", "EQUIPMENT_REPAIR")))
			.andExpect(jsonPath("$.byType[*].opened", contains(5, 1)))
			.andExpect(jsonPath("$.byType[*].closed", contains(1, 1)))
			.andExpect(jsonPath("$.byType[*].openNow", contains(3, 0)))
			// Most open first, then most opened, then by name.
			.andExpect(jsonPath("$.byCategory[*].key", contains("SOFTWARE", "COMPUTER", "NETWORK", "PRINTER", "OTHER")))
			.andExpect(jsonPath("$.byCategory[*].opened", contains(2, 1, 1, 1, 1)))
			.andExpect(jsonPath("$.byCategory[*].closed", contains(1, 0, 0, 1, 0)))
			.andExpect(jsonPath("$.byCategory[*].openNow", contains(1, 1, 1, 0, 0)))
			.andExpect(jsonPath("$.byPriority[*].key", contains("NORMAL", "URGENT")))
			.andExpect(jsonPath("$.byPriority[*].opened", contains(5, 1)))
			.andExpect(jsonPath("$.byDepartment[*].name", contains("Administration", null, "Finance Division")))
			.andExpect(jsonPath("$.byDepartment[0].key").value(this.administration))
			.andExpect(jsonPath("$.byDepartment[1].key").value(nullValue()))
			.andExpect(jsonPath("$.byDepartment[*].opened", contains(4, 1, 1)))
			.andExpect(jsonPath("$.byDepartment[*].closed", contains(1, 0, 1)))
			.andExpect(jsonPath("$.byDepartment[*].openNow", contains(2, 1, 0)))
			.andExpect(jsonPath("$.byLocation[*].name", contains(null, "Head Office", "Galle Centre")))
			.andExpect(jsonPath("$.byLocation[*].opened", contains(4, 1, 1)))
			.andExpect(jsonPath("$.byLocation[*].openNow", contains(2, 1, 0)))
			.andExpect(jsonPath("$.openByAge.underSevenDays").value(3))
			.andExpect(jsonPath("$.openByAge.sevenToThirtyDays").value(0))
			.andExpect(jsonPath("$.openByAge.overThirtyDays").value(0));
	}

	@Test
	void aReportCanBeNarrowedToADepartmentOrALocation() throws Exception {
		request("SOFTWARE");
		reported(this.officer.session(), "SERVICE_REQUEST", "NETWORK", this.finance, this.galle);
		reported(this.officer.session(), "SERVICE_REQUEST", "PRINTER", this.finance, this.headOffice);

		report(this.officer, "cases?departmentId=" + this.finance).andExpect(status().isOk())
			.andExpect(jsonPath("$.scope.department.id").value(this.finance))
			.andExpect(jsonPath("$.scope.department.code").value("FIN"))
			.andExpect(jsonPath("$.scope.department.name").value("Finance Division"))
			.andExpect(jsonPath("$.totals.opened").value(2))
			.andExpect(jsonPath("$.byDepartment[*].name", contains("Finance Division")));
		report(this.officer, "cases?locationId=" + this.galle).andExpect(status().isOk())
			.andExpect(jsonPath("$.scope.location.name").value("Galle Centre"))
			.andExpect(jsonPath("$.totals.opened").value(1))
			.andExpect(jsonPath("$.byCategory[*].key", contains("NETWORK")));
		report(this.officer, "cases?departmentId=" + this.finance + "&locationId=" + this.headOffice)
			.andExpect(jsonPath("$.totals.openNow").value(1))
			.andExpect(jsonPath("$.byCategory[*].key", contains("PRINTER")));
	}

	@Test
	void aDepartmentManagerGetsTheirOwnDepartmentAndNothingElse() throws Exception {
		request("SOFTWARE");
		closeRepair(repair("PRINTER"));
		reported(this.officer.session(), "SERVICE_REQUEST", "NETWORK", this.finance, null);
		reported(this.officer.session(), "EQUIPMENT_REPAIR", "COMPUTER", this.finance, null);

		// Nothing asked for, and still only Administration.
		report(this.manager, "cases").andExpect(status().isOk())
			.andExpect(jsonPath("$.scope.department.name").value("Administration"))
			.andExpect(jsonPath("$.totals.opened").value(2))
			.andExpect(jsonPath("$.totals.closed").value(1))
			.andExpect(jsonPath("$.totals.openNow").value(1))
			.andExpect(jsonPath("$.byDepartment[*].name", contains("Administration")));
		report(this.manager, "cases?departmentId=" + this.administration).andExpect(status().isOk())
			.andExpect(jsonPath("$.totals.opened").value(2));
		report(this.manager, "repair-turnaround").andExpect(status().isOk())
			.andExpect(jsonPath("$.scope.department.name").value("Administration"))
			.andExpect(jsonPath("$.overall.closed").value(1));
		report(this.manager, "breakdowns").andExpect(status().isOk())
			.andExpect(jsonPath("$.repairs").value(1))
			.andExpect(jsonPath("$.byCategory[*].key", contains("PRINTER")));

		// Another department is refused, not quietly swapped for their own.
		for (String report : new String[] { "cases", "repair-turnaround", "breakdowns", "cases.csv" }) {
			report(this.manager, report + "?departmentId=" + this.finance).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("report.other-department"));
		}
		// Who has how much work is about the whole IT staff.
		report(this.manager, "workload").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("report.not-allowed"));
	}

	@Test
	void anotherInstitutionsCasesAreNeverCounted() throws Exception {
		request("SOFTWARE");
		for (int i = 0; i < 3; i++) {
			as(this.b.administrator().session(), post(base(this.b) + "/cases").content("""
					{"type": "EQUIPMENT_REPAIR", "category": "PRINTER", "title": "Theirs", "description": "Help."}
					""")).andExpect(status().isCreated());
		}

		report(this.officer, "cases").andExpect(jsonPath("$.totals.opened").value(1))
			.andExpect(jsonPath("$.totals.openNow").value(1))
			.andExpect(jsonPath("$.byType[*].key", contains("SERVICE_REQUEST")));
		report(this.officer, "breakdowns").andExpect(jsonPath("$.repairs").value(0));
		as(this.b.administrator().session(), get(base(this.b) + "/reports/cases"))
			.andExpect(jsonPath("$.totals.opened").value(3))
			.andExpect(jsonPath("$.byType[*].key", contains("EQUIPMENT_REPAIR")));
		// Their administrator cannot ask for ours, and one of our departments means nothing there.
		as(this.b.administrator().session(), get(in("/reports/cases"))).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(this.b.administrator().session(), get(base(this.b) + "/reports/cases?departmentId=" + this.administration))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("report.unknown-department"));
	}

	@Test
	void aReportIsAboutItsPeriodButOpenCasesAreThoseOpenNow() throws Exception {
		String old = request("SOFTWARE");
		age(old, 45);
		String oldAndDone = request("NETWORK");
		closeRequest(oldAndDone);
		age(oldAndDone, 50, 40);
		String lastWeek = request("PRINTER");
		age(lastWeek, 10);
		closeRequest(request("OTHER"));

		// The last thirty days: two reported, one closed. Both that are open now show, however old.
		report(this.officer, "cases").andExpect(jsonPath("$.totals.opened").value(2))
			.andExpect(jsonPath("$.totals.closed").value(1))
			.andExpect(jsonPath("$.totals.openNow").value(2))
			.andExpect(jsonPath("$.openByAge.underSevenDays").value(0))
			.andExpect(jsonPath("$.openByAge.sevenToThirtyDays").value(1))
			.andExpect(jsonPath("$.openByAge.overThirtyDays").value(1));
		// Three weeks, two months ago: the two old ones were reported then, and one of them closed.
		report(this.officer, "cases?from=" + TODAY.minusDays(55) + "&to=" + TODAY.minusDays(35))
			.andExpect(jsonPath("$.period.from").value(TODAY.minusDays(55).toString()))
			.andExpect(jsonPath("$.totals.opened").value(2))
			.andExpect(jsonPath("$.totals.closed").value(1))
			.andExpect(jsonPath("$.totals.openNow").value(2))
			.andExpect(jsonPath("$.byCategory[?(@.key == 'NETWORK')].closed", contains(1)));
		// A period in which nothing happened.
		report(this.officer, "cases?from=" + TODAY.minusDays(200) + "&to=" + TODAY.minusDays(100))
			.andExpect(jsonPath("$.totals.opened").value(0))
			.andExpect(jsonPath("$.totals.closed").value(0))
			.andExpect(jsonPath("$.totals.openNow").value(2));
	}

	@Test
	void aPeriodThatMakesNoSenseIsRefused() throws Exception {
		report(this.officer, "cases?from=" + TODAY + "&to=" + TODAY.minusDays(1)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("report.invalid-period"));
		report(this.officer, "workload?from=" + TODAY.minusDays(400) + "&to=" + TODAY)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("report.period-too-long"));
		report(this.officer, "breakdowns?from=yesterday").andExpect(status().isBadRequest());
		report(this.officer, "cases?departmentId=" + java.util.UUID.randomUUID()).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("report.unknown-department"));
		report(this.officer, "cases?locationId=" + java.util.UUID.randomUUID()).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("report.unknown-location"));
	}

	// --- how long repairs take ---------------------------------------------------------------

	@Test
	void turnaroundIsMeasuredFromReportedToClosedForRepairsOnly() throws Exception {
		String slow = repair("PRINTER");
		closeRepair(slow);
		age(slow, 10);
		String quicker = repair("PRINTER");
		closeRepair(quicker);
		age(quicker, 4);
		String quick = repair("COMPUTER");
		closeRepair(quick);
		age(quick, 1);
		// None of these count: not a repair, cancelled, still open.
		String request = request("SOFTWARE");
		closeRequest(request);
		age(request, 100);
		cancel(repair("PRINTER"));
		age(repair("OTHER"), 20);

		report(this.officer, "repair-turnaround").andExpect(status().isOk())
			.andExpect(jsonPath("$.overall.closed").value(3))
			.andExpect(jsonPath("$.overall.averageDays").value(5.0))
			.andExpect(jsonPath("$.overall.medianDays").value(4.0))
			.andExpect(jsonPath("$.overall.longestDays").value(10.0))
			.andExpect(jsonPath("$.byCategory[*].key", contains("PRINTER", "COMPUTER")))
			.andExpect(jsonPath("$.byCategory[*].name", contains("Printer", "Computer")))
			.andExpect(jsonPath("$.byCategory[*].closed", contains(2, 1)))
			.andExpect(jsonPath("$.byCategory[*].averageDays", contains(7.0, 1.0)))
			.andExpect(jsonPath("$.byCategory[*].medianDays", contains(7.0, 1.0)))
			.andExpect(jsonPath("$.byCategory[*].longestDays", contains(10.0, 1.0)));
	}

	@Test
	void whenNoRepairWasClosedThereIsNoAverageRatherThanZeroDays() throws Exception {
		repair("PRINTER");

		report(this.officer, "repair-turnaround").andExpect(status().isOk())
			.andExpect(jsonPath("$.overall.closed").value(0))
			.andExpect(jsonPath("$.overall.averageDays").value(nullValue()))
			.andExpect(jsonPath("$.overall.medianDays").value(nullValue()))
			.andExpect(jsonPath("$.overall.longestDays").value(nullValue()))
			.andExpect(jsonPath("$.byCategory", empty()));
	}

	// --- what breaks -------------------------------------------------------------------------

	@Test
	void breakdownsSayWhatBreaksWhereAndWhichAssetsMostOften() throws Exception {
		String printer = asset("PRINTER", this.headOffice, null, null);
		String laptop = asset("LAPTOP", this.galle, null, null);
		String spare = asset("LAPTOP", this.galle, null, null);
		repairOf(printer, "PRINTER");
		repairOf(printer, "PRINTER");
		repairOf(laptop, "COMPUTER");
		repair("PRINTER");
		// A cancelled repair was no breakdown, and a service request is none either.
		cancel(repairOf(spare, "COMPUTER"));
		request("PRINTER");
		// Long ago is outside the period.
		age(repairOf(spare, "COMPUTER"), 90);

		report(this.officer, "breakdowns").andExpect(status().isOk())
			.andExpect(jsonPath("$.repairs").value(4))
			.andExpect(jsonPath("$.byCategory[*].key", contains("PRINTER", "COMPUTER")))
			.andExpect(jsonPath("$.byCategory[*].count", contains(3, 1)))
			.andExpect(jsonPath("$.byDepartment[*].name", contains(null, "Administration")))
			.andExpect(jsonPath("$.byDepartment[*].count", contains(3, 1)))
			.andExpect(jsonPath("$.mostRepaired", hasSize(2)))
			.andExpect(jsonPath("$.mostRepaired[0].asset.id").value(printer))
			.andExpect(jsonPath("$.mostRepaired[0].asset.assetNumber", startsWith("AST-")))
			.andExpect(jsonPath("$.mostRepaired[0].asset.description").value("A printer"))
			.andExpect(jsonPath("$.mostRepaired[0].repairs").value(2))
			.andExpect(jsonPath("$.mostRepaired[1].asset.id").value(laptop))
			.andExpect(jsonPath("$.mostRepaired[1].repairs").value(1));
		report(this.officer, "breakdowns?from=" + TODAY.minusDays(120) + "&to=" + TODAY.minusDays(60))
			.andExpect(jsonPath("$.repairs").value(1))
			.andExpect(jsonPath("$.mostRepaired[*].asset.id", contains(spare)));
	}

	// --- who has how much work ---------------------------------------------------------------

	@Test
	void workloadListsEveryoneWhoWorksOnCasesAlsoThoseWithNothing() throws Exception {
		JoinedMember second = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		assign(request("SOFTWARE"), this.officer.membershipId());
		String done = request("NETWORK");
		assign(done, this.officer.membershipId());
		closeRequest(done);
		age(done, 2);
		assign(request("PRINTER"), second.membershipId());
		request("OTHER");

		asAdmin(get(in("/reports/workload"))).andExpect(status().isOk())
			.andExpect(jsonPath("$.members", hasSize(3)))
			.andExpect(jsonPath("$.members[0].member.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.members[0].member.displayName").value("Nimal Silva"))
			.andExpect(jsonPath("$.members[0].member.active").value(true))
			.andExpect(jsonPath("$.members[0].openNow").value(1))
			.andExpect(jsonPath("$.members[0].closed").value(1))
			.andExpect(jsonPath("$.members[0].averageDaysToClose").value(2.0))
			.andExpect(jsonPath("$.members[1].member.membershipId").value(second.membershipId().toString()))
			.andExpect(jsonPath("$.members[1].openNow").value(1))
			.andExpect(jsonPath("$.members[1].closed").value(0))
			.andExpect(jsonPath("$.members[1].averageDaysToClose").value(nullValue()))
			// The administrator may work on cases too and has none.
			.andExpect(jsonPath("$.members[2].member.membershipId").value(this.admin.toString()))
			.andExpect(jsonPath("$.members[2].openNow").value(0))
			.andExpect(jsonPath("$.unassigned.openNow").value(1))
			.andExpect(jsonPath("$.unassigned.closed").value(0));
		report(this.officer, "workload").andExpect(status().isOk());
		report(this.keeper, "workload").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("report.not-allowed"));
	}

}
