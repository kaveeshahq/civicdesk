package com.civicdesk.reporting;

import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The reports about the asset register count the right assets and work, for the right reader. */
class AssetReportIT extends ReportScenario {

	/**
	 * Two laptops, one of them with Administration and one under repair at the Galle Centre, a
	 * printer with nothing written down about cost or warranty, a printer that was disposed
	 * of, and a scanner entered by mistake.
	 */
	private String[] aRegister() throws Exception {
		String withAdministration = asset("LAPTOP", this.headOffice, "250000.00", TODAY.plusDays(10));
		giveToDepartment(withAdministration, this.administration);
		String underRepair = asset("LAPTOP", this.galle, "150000.50", TODAY.minusDays(5));
		as(this.keeper, put(in("/assets/" + underRepair + "/status")).content("{\"status\": \"UNDER_REPAIR\"}"))
			.andExpect(status().isOk());
		String bare = asset("PRINTER", this.headOffice, null, null);
		String gone = asset("PRINTER", this.headOffice, "60000.00", TODAY.plusDays(200));
		as(this.keeper, post(in("/assets/" + gone + "/dispose")).content("""
				{"disposedOn": "%s", "method": "CONDEMNED", "reason": "Beyond repair."}
				""".formatted(TODAY))).andExpect(status().isOk());
		String mistake = asset("SCANNER", this.headOffice, "9999.00", TODAY.plusDays(3));
		as(this.keeper, post(in("/assets/" + mistake + "/withdraw")).content("{\"reason\": \"Entered twice.\"}"))
			.andExpect(status().isOk());
		return new String[] { withAdministration, underRepair, bare, gone };
	}

	@Test
	void theInventorySaysWhatTheInstitutionHasAndWhatItCost() throws Exception {
		aRegister();

		report(this.keeper, "assets").andExpect(status().isOk())
			.andExpect(jsonPath("$.asOf").value(TODAY.toString()))
			.andExpect(jsonPath("$.scope.department").value(nullValue()))
			.andExpect(jsonPath("$.totals.inRegister").value(3))
			.andExpect(jsonPath("$.totals.disposed").value(1))
			.andExpect(jsonPath("$.totals.purchaseValue").value(400000.50))
			.andExpect(jsonPath("$.totals.withoutCost").value(1))
			.andExpect(jsonPath("$.byCategory[*].key", contains("LAPTOP", "PRINTER")))
			.andExpect(jsonPath("$.byCategory[*].name", contains("Laptop", "Printer")))
			.andExpect(jsonPath("$.byCategory[*].assets", contains(2, 1)))
			.andExpect(jsonPath("$.byCategory[*].purchaseValue", contains(400000.50, 0.0)))
			.andExpect(jsonPath("$.byStatus[?(@.key == 'UNDER_REPAIR')].assets", contains(1)))
			.andExpect(jsonPath("$.byStatus[?(@.key == 'UNDER_REPAIR')].name", contains("Under repair")))
			.andExpect(jsonPath("$.byStatus[?(@.key == 'DISPOSED')]").isEmpty())
			.andExpect(jsonPath("$.byCondition[*].key", contains("GOOD")))
			.andExpect(jsonPath("$.byCondition[*].assets", contains(3)))
			.andExpect(jsonPath("$.byDepartment[*].name", contains(null, "Administration")))
			.andExpect(jsonPath("$.byDepartment[*].assets", contains(2, 1)))
			.andExpect(jsonPath("$.byDepartment[1].purchaseValue").value(250000.00))
			.andExpect(jsonPath("$.byLocation[*].name", contains("Head Office", "Galle Centre")))
			.andExpect(jsonPath("$.byLocation[*].assets", contains(2, 1)))
			.andExpect(jsonPath("$.warranty.soonDays").value(30))
			.andExpect(jsonPath("$.warranty.expired").value(1))
			.andExpect(jsonPath("$.warranty.endingSoon").value(1))
			.andExpect(jsonPath("$.warranty.later").value(0))
			.andExpect(jsonPath("$.warranty.notRecorded").value(1));
		// The IT Officer and the administrator see the same; narrowing works as for cases.
		report(this.officer, "assets?locationId=" + this.galle).andExpect(status().isOk())
			.andExpect(jsonPath("$.scope.location.name").value("Galle Centre"))
			.andExpect(jsonPath("$.totals.inRegister").value(1))
			.andExpect(jsonPath("$.totals.purchaseValue").value(150000.50));
		asAdmin(get(in("/reports/assets?departmentId=" + this.administration))).andExpect(status().isOk())
			.andExpect(jsonPath("$.totals.inRegister").value(1))
			.andExpect(jsonPath("$.totals.disposed").value(0));
	}

	@Test
	void aDepartmentManagerIsToldHowManyAssetsTheirDepartmentHasAndNothingAboutMoney() throws Exception {
		aRegister();

		report(this.manager, "assets").andExpect(status().isOk())
			.andExpect(jsonPath("$.scope.department.name").value("Administration"))
			.andExpect(jsonPath("$.totals.inRegister").value(1))
			.andExpect(jsonPath("$.byCategory[*].key", contains("LAPTOP")))
			.andExpect(jsonPath("$.byLocation[*].name", contains("Head Office")))
			// What it cost and how long its warranty runs is not shown to them on the asset either.
			.andExpect(jsonPath("$.totals.purchaseValue").value(nullValue()))
			.andExpect(jsonPath("$.totals.withoutCost").value(nullValue()))
			.andExpect(jsonPath("$.byCategory[0].purchaseValue").value(nullValue()))
			.andExpect(jsonPath("$.byDepartment[0].purchaseValue").value(nullValue()))
			.andExpect(jsonPath("$.warranty").value(nullValue()));
		report(this.manager, "assets?departmentId=" + this.finance).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("report.other-department"));
		// Maintenance records are not open to them at all, so neither is their report.
		report(this.manager, "maintenance").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("report.not-allowed"));
		report(this.manager, "maintenance.csv").andExpect(status().isForbidden());
	}

	@Test
	void maintenanceIsCountedForItsPeriodWithWhatItCost() throws Exception {
		String[] register = aRegister();
		String laptop = register[0];
		String printer = register[2];
		maintained(laptop, "REPAIR", TODAY.minusDays(3), "12000.00");
		maintained(laptop, "SERVICE", TODAY.minusDays(20), null);
		maintained(printer, "REPAIR", TODAY, "3500.50");
		// Outside the usual period, and one written down by mistake.
		maintained(printer, "UPGRADE", TODAY.minusDays(45), "999.00");
		String mistake = maintained(printer, "REPAIR", TODAY.minusDays(1), "70000.00");
		as(this.keeper, post(in("/assets/" + printer + "/maintenance/" + mistake + "/withdraw"))
			.content("{\"reason\": \"Wrong asset.\"}")).andExpect(status().isOk());

		report(this.keeper, "maintenance").andExpect(status().isOk())
			.andExpect(jsonPath("$.period.from").value(TODAY.minusDays(29).toString()))
			.andExpect(jsonPath("$.totals.records").value(3))
			.andExpect(jsonPath("$.totals.cost").value(15500.50))
			.andExpect(jsonPath("$.totals.withoutCost").value(1))
			.andExpect(jsonPath("$.byKind[*].key", contains("REPAIR", "SERVICE")))
			.andExpect(jsonPath("$.byKind[*].name", contains("Repair", "Service")))
			.andExpect(jsonPath("$.byKind[*].records", contains(2, 1)))
			.andExpect(jsonPath("$.byKind[*].cost", contains(15500.50, 0.0)))
			.andExpect(jsonPath("$.byCategory[*].key", contains("LAPTOP", "PRINTER")))
			.andExpect(jsonPath("$.byCategory[*].cost", contains(12000.00, 3500.50)))
			// Under the department that has the asset today.
			.andExpect(jsonPath("$.byDepartment[*].name", contains("Administration", null)))
			.andExpect(jsonPath("$.byDepartment[*].records", contains(2, 1)))
			.andExpect(jsonPath("$.byLocation[*].name", contains("Head Office")));
		// The first and the last day both count.
		report(this.officer, "maintenance?from=" + TODAY.minusDays(45) + "&to=" + TODAY.minusDays(20))
			.andExpect(jsonPath("$.totals.records").value(2))
			.andExpect(jsonPath("$.byKind[*].key", contains("SERVICE", "UPGRADE")));
		report(this.officer, "maintenance?departmentId=" + this.administration)
			.andExpect(jsonPath("$.totals.records").value(2))
			.andExpect(jsonPath("$.totals.cost").value(12000.00));
	}

	@Test
	void anotherInstitutionsAssetsAreNeverCounted() throws Exception {
		aRegister();
		String theirPlace = location(this.b, "HO", "Their Head Office");
		as(this.b.administrator().session(), post(base(this.b) + "/assets").content("""
				{"category": "SERVER", "description": "Their server", "locationId": "%s", "purchaseCost": 5000000}
				""".formatted(theirPlace))).andExpect(status().isCreated());

		report(this.keeper, "assets").andExpect(jsonPath("$.totals.inRegister").value(3))
			.andExpect(jsonPath("$.totals.purchaseValue").value(400000.50))
			.andExpect(jsonPath("$.byCategory[?(@.key == 'SERVER')]").isEmpty());
		as(this.b.administrator().session(), get(base(this.b) + "/reports/assets"))
			.andExpect(jsonPath("$.totals.inRegister").value(1))
			.andExpect(jsonPath("$.byCategory[*].key", contains("SERVER")));
		as(this.b.administrator().session(), get(base(this.b) + "/reports/assets?locationId=" + this.headOffice))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("report.unknown-location"));
	}

}
