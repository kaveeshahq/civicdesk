package com.civicdesk.reporting;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Every report can be downloaded for a spreadsheet, with the numbers the report itself gives. */
class ReportCsvIT extends ReportScenario {

	private static final String MARK = "\uFEFF";

	private String download(MvcResult result) throws Exception {
		assertThat(result.getResponse().getContentType()).isEqualTo("text/csv;charset=UTF-8");
		assertThat(result.getResponse().getContentAsByteArray()).startsWith((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
		String text = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
		assertThat(text).startsWith(MARK);
		return text.substring(1);
	}

	private static String fileName(MvcResult result) {
		return result.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION);
	}

	@Test
	void theCaseReportDownloadsAsOneTableNamedAfterWhatItCovers() throws Exception {
		request("SOFTWARE");
		closeRepair(repair("PRINTER"));
		reported(this.officer.session(), "SERVICE_REQUEST", "NETWORK", this.finance, this.galle);

		MvcResult whole = report(this.officer, "cases.csv").andExpect(status().isOk()).andReturn();
		assertThat(fileName(whole)).isEqualTo("attachment; filename=\"civicdesk-cases-" + TODAY.minusDays(29) + "-to-"
				+ TODAY + ".csv\"");
		assertThat(download(whole).split("\r\n")).containsExactly("Group,Item,Opened,Closed,Open now",
				"Total,All cases,3,1,2", "Type,Service request,2,0,2", "Type,Equipment repair,1,1,0",
				"Category,Network,1,0,1", "Category,Software,1,0,1", "Category,Printer,1,1,0",
				"Priority,Normal,3,1,2", "Department,Administration,2,1,1", "Department,Finance Division,1,0,1",
				"Location,(none),2,1,1", "Location,Galle Centre,1,0,1", "Stage of open cases,Reported,,,2",
				"Age of open cases,Under 7 days,,,2", "Age of open cases,7 to 30 days,,,0",
				"Age of open cases,Over 30 days,,,0");

		// Narrowed, the file says so in its name; a manager's file is their department's.
		MvcResult narrowed = report(this.officer,
				"cases.csv?departmentId=" + this.finance + "&locationId=" + this.galle + "&from=" + TODAY.minusDays(6))
			.andExpect(status().isOk())
			.andReturn();
		assertThat(fileName(narrowed)).isEqualTo("attachment; filename=\"civicdesk-cases-FIN-GAL-" + TODAY.minusDays(6)
				+ "-to-" + TODAY + ".csv\"");
		assertThat(download(narrowed)).contains("Total,All cases,1,0,1\r\n");
		MvcResult managers = report(this.manager, "cases.csv").andExpect(status().isOk()).andReturn();
		assertThat(fileName(managers)).contains("civicdesk-cases-ADM-");
		assertThat(download(managers)).contains("Total,All cases,2,1,1\r\n").doesNotContain("Finance");
	}

	@Test
	void theOtherCaseReportsDownloadToo() throws Exception {
		String printer = asset("PRINTER", this.headOffice, null, null);
		String broken = repairOf(printer, "PRINTER");
		assign(broken, this.officer.membershipId());
		closeRepair(broken);
		age(broken, 3);
		repair("COMPUTER");

		assertThat(download(report(this.officer, "repair-turnaround.csv").andExpect(status().isOk()).andReturn())
			.split("\r\n")).containsExactly("Category,Repairs closed,Average days,Median days,Longest days",
					"All repairs,1,3.0,3.0,3.0", "Printer,1,3.0,3.0,3.0");
		String breakdowns = download(report(this.officer, "breakdowns.csv").andExpect(status().isOk()).andReturn());
		assertThat(breakdowns).startsWith("Group,Item,Repair cases\r\nTotal,All repairs,2\r\n")
			.contains("Category,Computer,1\r\n")
			.contains("Department,Administration,1\r\n")
			.containsPattern("Asset,AST-\\S+ A printer,1\r\n");
		String workload = download(report(this.officer, "workload.csv").andExpect(status().isOk()).andReturn());
		assertThat(workload).startsWith("Member,Open now,Closed,Average days to close\r\nNimal Silva,0,1,3.0\r\n")
			.endsWith("(none),1,0,\r\n");
	}

	@Test
	void theRegisterAndItsMaintenanceDownloadWithTheirMoney() throws Exception {
		String laptop = asset("LAPTOP", this.headOffice, "250000.00", TODAY.plusDays(10));
		giveToDepartment(laptop, this.administration);
		asset("PRINTER", this.galle, null, null);
		maintained(laptop, "REPAIR", TODAY, "12000.00");

		MvcResult assets = report(this.keeper, "assets.csv").andExpect(status().isOk()).andReturn();
		assertThat(fileName(assets)).isEqualTo("attachment; filename=\"civicdesk-assets-" + TODAY + ".csv\"");
		assertThat(download(assets).split("\r\n")).containsExactly("Group,Item,Assets,Purchase value",
				"Total,In the register,2,250000.00", "Total,\"Of those, without a purchase cost\",1,",
				"Total,Disposed,0,", "Status,In store,1,0.00", "Status,In use,1,250000.00",
				"Category,Laptop,1,250000.00", "Category,Printer,1,0.00", "Condition,Good,2,250000.00",
				"Department,Administration,1,250000.00", "Department,(none),1,0.00", "Location,Galle Centre,1,0.00",
				"Location,Head Office,1,250000.00", "Warranty,Expired,0,", "Warranty,Ending within 30 days,1,",
				"Warranty,Ending later,0,", "Warranty,Not recorded,1,");
		assertThat(download(report(this.keeper, "maintenance.csv").andExpect(status().isOk()).andReturn())
			.split("\r\n")).containsExactly("Group,Item,Records,Cost", "Total,All work,1,12000.00",
					"Total,\"Of that, without a cost\",0,", "Kind,Repair,1,12000.00", "Category,Laptop,1,12000.00",
					"Department,Administration,1,12000.00", "Location,Head Office,1,12000.00");

		// A department manager's file has the counts and no money in it.
		String managers = download(report(this.manager, "assets.csv").andExpect(status().isOk()).andReturn());
		assertThat(managers).contains("Total,In the register,1,\r\n")
			.contains("Category,Laptop,1,\r\n")
			.doesNotContain("250000")
			.doesNotContain("Warranty")
			.doesNotContain("purchase cost");
	}

	@Test
	void theOverviewDownloadsWithOnlyThePartsItsReaderSees() throws Exception {
		request("SOFTWARE");

		MvcResult officers = report(this.officer, "overview.csv").andExpect(status().isOk()).andReturn();
		assertThat(fileName(officers)).isEqualTo("attachment; filename=\"civicdesk-overview-" + TODAY + ".csv\"");
		assertThat(download(officers)).startsWith("Area,Figure,Count\r\nCases,Open,1\r\n")
			.contains("Transfers,On the way,0\r\n")
			.contains("Procurement,Waiting for a decision,0\r\n");
		assertThat(download(report(this.keeper, "overview.csv").andExpect(status().isOk()).andReturn()))
			.doesNotContain("Cases,")
			.doesNotContain("Transfers,")
			.contains("Assets,In the register,0\r\n");
	}

	@Test
	void aDownloadIsRefusedLikeTheReportItself() throws Exception {
		this.mockMvc.perform(get(in("/reports/cases.csv"))).andExpect(status().isUnauthorized());
		report(this.staff, "assets.csv").andExpect(status().isForbidden());
		as(this.b.administrator().session(), get(in("/reports/cases.csv"))).andExpect(status().isNotFound());
	}

}
