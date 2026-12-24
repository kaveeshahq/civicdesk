package com.civicdesk.reporting;

import java.util.List;

import com.civicdesk.reporting.AssetReportService.AssetReport;
import com.civicdesk.reporting.AssetReportService.MaintenanceReport;
import com.civicdesk.reporting.CaseReportService.BreakdownReport;
import com.civicdesk.reporting.CaseReportService.CaseReport;
import com.civicdesk.reporting.CaseReportService.RepairedAssetLine;
import com.civicdesk.reporting.CaseReportService.TurnaroundReport;
import com.civicdesk.reporting.CaseReportService.WorkloadLine;
import com.civicdesk.reporting.CaseReportService.WorkloadReport;
import com.civicdesk.reporting.Lines.AssetLine;
import com.civicdesk.reporting.Lines.CaseLine;
import com.civicdesk.reporting.Lines.Count;
import com.civicdesk.reporting.Lines.MaintenanceLine;
import com.civicdesk.reporting.Lines.TurnaroundLine;
import com.civicdesk.reporting.OverviewService.Overview;
import com.civicdesk.shared.csv.CsvTable;

/**
 * Each report as one table for a spreadsheet. A report has several parts (by category, by
 * department and so on); they go under each other with the part named in the first column, so
 * that a spreadsheet can filter on it. The numbers are the ones the report itself gives.
 */
final class ReportCsv {

	/** What stands in for a department, location or person where a record has none. */
	static final String NONE = "(none)";

	private ReportCsv() {
	}

	static CsvTable of(Overview overview) {
		CsvTable table = new CsvTable("Area", "Figure", "Count");
		if (overview.cases() != null) {
			table.row("Cases", "Open", overview.cases().open())
				.row("Cases", "Open and nobody works on them", overview.cases().unassigned())
				.row("Cases", "Waiting for approval", overview.cases().awaitingApproval());
		}
		if (overview.assets() != null) {
			table.row("Assets", "In the register", overview.assets().inRegister())
				.row("Assets", "Under repair", overview.assets().underRepair());
			if (overview.assets().warrantyEndingSoon() != null) {
				table.row("Assets", "Warranty ending soon", overview.assets().warrantyEndingSoon());
			}
		}
		if (overview.transfers() != null) {
			table.row("Transfers", "Waiting to leave", overview.transfers().waitingToLeave())
				.row("Transfers", "On the way", overview.transfers().onTheWay());
		}
		if (overview.incidents() != null) {
			table.row("Incidents", "Current", overview.incidents().current())
				.row("Incidents", "Current and major", overview.incidents().major());
		}
		if (overview.procurement() != null) {
			table.row("Procurement", "Waiting for a decision", overview.procurement().awaitingDecision())
				.row("Procurement", "Approved and not ordered", overview.procurement().awaitingOrder())
				.row("Procurement", "Ordered and not arrived", overview.procurement().awaitingDelivery());
		}
		return table;
	}

	static CsvTable of(CaseReport report) {
		CsvTable table = new CsvTable("Group", "Item", "Opened", "Closed", "Open now");
		table.row("Total", "All cases", report.totals().opened(), report.totals().closed(),
				report.totals().openNow());
		cases(table, "Type", report.byType());
		cases(table, "Category", report.byCategory());
		cases(table, "Priority", report.byPriority());
		cases(table, "Department", report.byDepartment());
		cases(table, "Location", report.byLocation());
		for (Count stage : report.byStatus()) {
			table.row("Stage of open cases", stage.name(), null, null, stage.count());
		}
		table.row("Age of open cases", "Under 7 days", null, null, report.openByAge().underSevenDays())
			.row("Age of open cases", "7 to 30 days", null, null, report.openByAge().sevenToThirtyDays())
			.row("Age of open cases", "Over 30 days", null, null, report.openByAge().overThirtyDays());
		return table;
	}

	private static void cases(CsvTable table, String group, List<CaseLine> lines) {
		for (CaseLine line : lines) {
			table.row(group, named(line.name()), line.opened(), line.closed(), line.openNow());
		}
	}

	static CsvTable of(TurnaroundReport report) {
		CsvTable table = new CsvTable("Category", "Repairs closed", "Average days", "Median days", "Longest days");
		table.row("All repairs", report.overall().closed(), report.overall().averageDays(),
				report.overall().medianDays(), report.overall().longestDays());
		for (TurnaroundLine line : report.byCategory()) {
			table.row(line.name(), line.closed(), line.averageDays(), line.medianDays(), line.longestDays());
		}
		return table;
	}

	static CsvTable of(BreakdownReport report) {
		CsvTable table = new CsvTable("Group", "Item", "Repair cases");
		table.row("Total", "All repairs", report.repairs());
		counts(table, "Category", report.byCategory());
		counts(table, "Department", report.byDepartment());
		counts(table, "Location", report.byLocation());
		for (RepairedAssetLine line : report.mostRepaired()) {
			table.row("Asset", line.asset().assetNumber() + " " + line.asset().description(), line.repairs());
		}
		return table;
	}

	private static void counts(CsvTable table, String group, List<Count> lines) {
		for (Count line : lines) {
			table.row(group, named(line.name()), line.count());
		}
	}

	static CsvTable of(AssetReport report) {
		CsvTable table = new CsvTable("Group", "Item", "Assets", "Purchase value");
		table.row("Total", "In the register", report.totals().inRegister(), report.totals().purchaseValue());
		if (report.totals().withoutCost() != null) {
			table.row("Total", "Of those, without a purchase cost", report.totals().withoutCost(), null);
		}
		table.row("Total", "Disposed", report.totals().disposed(), null);
		assets(table, "Status", report.byStatus());
		assets(table, "Category", report.byCategory());
		assets(table, "Condition", report.byCondition());
		assets(table, "Department", report.byDepartment());
		assets(table, "Location", report.byLocation());
		if (report.warranty() != null) {
			table.row("Warranty", "Expired", report.warranty().expired(), null)
				.row("Warranty", "Ending within " + report.warranty().soonDays() + " days",
						report.warranty().endingSoon(), null)
				.row("Warranty", "Ending later", report.warranty().later(), null)
				.row("Warranty", "Not recorded", report.warranty().notRecorded(), null);
		}
		return table;
	}

	private static void assets(CsvTable table, String group, List<AssetLine> lines) {
		for (AssetLine line : lines) {
			table.row(group, named(line.name()), line.assets(), line.purchaseValue());
		}
	}

	static CsvTable of(MaintenanceReport report) {
		CsvTable table = new CsvTable("Group", "Item", "Records", "Cost");
		table.row("Total", "All work", report.totals().records(), report.totals().cost())
			.row("Total", "Of that, without a cost", report.totals().withoutCost(), null);
		work(table, "Kind", report.byKind());
		work(table, "Category", report.byCategory());
		work(table, "Department", report.byDepartment());
		work(table, "Location", report.byLocation());
		return table;
	}

	private static void work(CsvTable table, String group, List<MaintenanceLine> lines) {
		for (MaintenanceLine line : lines) {
			table.row(group, named(line.name()), line.records(), line.cost());
		}
	}

	static CsvTable of(WorkloadReport report) {
		CsvTable table = new CsvTable("Member", "Open now", "Closed", "Average days to close");
		for (WorkloadLine line : report.members()) {
			table.row(line.member().active() ? line.member().displayName()
					: line.member().displayName() + " (no longer here)", line.openNow(), line.closed(),
					line.averageDaysToClose());
		}
		table.row(NONE, report.unassigned().openNow(), report.unassigned().closed(), null);
		return table;
	}

	private static String named(String name) {
		return (name != null) ? name : NONE;
	}

}
