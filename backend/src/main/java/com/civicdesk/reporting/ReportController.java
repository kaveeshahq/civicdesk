package com.civicdesk.reporting;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import com.civicdesk.reporting.AssetReportService.AssetReport;
import com.civicdesk.reporting.AssetReportService.MaintenanceReport;
import com.civicdesk.reporting.CaseReportService.BreakdownReport;
import com.civicdesk.reporting.CaseReportService.CaseReport;
import com.civicdesk.reporting.CaseReportService.TurnaroundReport;
import com.civicdesk.reporting.CaseReportService.WorkloadReport;
import com.civicdesk.reporting.OverviewService.Overview;
import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import com.civicdesk.shared.audit.AuditTrail;
import com.civicdesk.shared.csv.CsvTable;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The reports. Every one of them can be read as JSON, or downloaded as a CSV file by putting
 * {@code .csv} after its name: the same numbers, for a spreadsheet.
 *
 * <p>The permission asked for here only opens the door. Which reports a member gets, and
 * whether for the whole institution or their own department, is decided report by report from
 * what they may see of the records it counts.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/reports")
@PreAuthorize("hasAuthority('" + Authorities.INSTITUTION_REPORT_VIEW + "')")
@Tag(name = "Reports",
		description = "Numbers for those who run IT and the institution, counted from the records each time."
				+ " Add .csv to a report's name to download it for a spreadsheet")
class ReportController {

	private static final String CSV = "text/csv";

	private static final MediaType CSV_UTF8 = new MediaType("text", "csv", StandardCharsets.UTF_8);

	private final OverviewService overview;

	private final CaseReportService cases;

	private final AssetReportService assets;

	private final AuditTrail audit;

	private final ZoneId timeZone;

	ReportController(OverviewService overview, CaseReportService cases, AssetReportService assets, AuditTrail audit,
			@Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.overview = overview;
		this.cases = cases;
		this.assets = assets;
		this.audit = audit;
		this.timeZone = ZoneId.of(timeZone);
	}

	@GetMapping("/overview")
	@Operation(summary = "The headline numbers right now: cases, assets, transfers, incidents and procurement."
			+ " A part is left out (null) for a reader who may not see that kind of record.")
	public Overview overview(@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.overview.overview(access);
	}

	@GetMapping(value = "/overview.csv", produces = CSV)
	@Operation(summary = "The overview as a CSV file.")
	public ResponseEntity<byte[]> overviewCsv(
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		Overview report = this.overview.overview(access);
		LocalDate day = LocalDate.ofInstant(report.asOf(), this.timeZone);
		return file(ReportCsv.of(report), "overview", null, null, day, access);
	}

	@GetMapping("/cases")
	@Operation(summary = "Pending and completed cases: reported and closed in the period, and open now, by type,"
			+ " category, priority, department and location; the open ones by stage and by age."
			+ " The period is the last 30 days unless from and to say otherwise.")
	public CaseReport cases(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) UUID departmentId, @RequestParam(required = false) UUID locationId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.cases.cases(from, to, departmentId, locationId, access);
	}

	@GetMapping(value = "/cases.csv", produces = CSV)
	@Operation(summary = "The case report as a CSV file.")
	public ResponseEntity<byte[]> casesCsv(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) UUID departmentId, @RequestParam(required = false) UUID locationId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		CaseReport report = this.cases.cases(from, to, departmentId, locationId, access);
		return file(ReportCsv.of(report), "cases", report.scope(), report.period(), null, access);
	}

	@GetMapping("/repair-turnaround")
	@Operation(summary = "How long the equipment repairs closed in the period took, from being reported to being"
			+ " closed: average, median and longest, in days, overall and by category.")
	public TurnaroundReport turnaround(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) UUID departmentId, @RequestParam(required = false) UUID locationId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.cases.turnaround(from, to, departmentId, locationId, access);
	}

	@GetMapping(value = "/repair-turnaround.csv", produces = CSV)
	@Operation(summary = "The repair turnaround report as a CSV file.")
	public ResponseEntity<byte[]> turnaroundCsv(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) UUID departmentId, @RequestParam(required = false) UUID locationId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		TurnaroundReport report = this.cases.turnaround(from, to, departmentId, locationId, access);
		return file(ReportCsv.of(report), "repair-turnaround", report.scope(), report.period(), null, access);
	}

	@GetMapping("/breakdowns")
	@Operation(summary = "What breaks: the equipment repairs reported in the period by category, department and"
			+ " location, and the ten assets they named most often. Cancelled cases are left out.")
	public BreakdownReport breakdowns(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) UUID departmentId, @RequestParam(required = false) UUID locationId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.cases.breakdowns(from, to, departmentId, locationId, access);
	}

	@GetMapping(value = "/breakdowns.csv", produces = CSV)
	@Operation(summary = "The breakdown report as a CSV file.")
	public ResponseEntity<byte[]> breakdownsCsv(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) UUID departmentId, @RequestParam(required = false) UUID locationId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		BreakdownReport report = this.cases.breakdowns(from, to, departmentId, locationId, access);
		return file(ReportCsv.of(report), "breakdowns", report.scope(), report.period(), null, access);
	}

	@GetMapping("/workload")
	@Operation(summary = "Who has how much work: for everyone who works on cases, the open cases they have now,"
			+ " the cases of theirs closed in the period, and how long those took on average. Only for those"
			+ " who see every case.")
	public WorkloadReport workload(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.cases.workload(from, to, access);
	}

	@GetMapping(value = "/workload.csv", produces = CSV)
	@Operation(summary = "The workload report as a CSV file.")
	public ResponseEntity<byte[]> workloadCsv(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		WorkloadReport report = this.cases.workload(from, to, access);
		return file(ReportCsv.of(report), "workload", null, report.period(), null, access);
	}

	@GetMapping("/assets")
	@Operation(summary = "The asset inventory as it is today: how many assets by status, category, condition,"
			+ " department and location, what they cost, and where their warranties stand.")
	public AssetReport assets(@RequestParam(required = false) UUID departmentId,
			@RequestParam(required = false) UUID locationId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.assets.assets(departmentId, locationId, access);
	}

	@GetMapping(value = "/assets.csv", produces = CSV)
	@Operation(summary = "The asset inventory as a CSV file.")
	public ResponseEntity<byte[]> assetsCsv(@RequestParam(required = false) UUID departmentId,
			@RequestParam(required = false) UUID locationId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		AssetReport report = this.assets.assets(departmentId, locationId, access);
		return file(ReportCsv.of(report), "assets", report.scope(), null, report.asOf(), access);
	}

	@GetMapping("/maintenance")
	@Operation(summary = "The maintenance work done in the period, by kind of work and by the category,"
			+ " department and location of the asset, with what it cost.")
	public MaintenanceReport maintenance(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) UUID departmentId, @RequestParam(required = false) UUID locationId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.assets.maintenance(from, to, departmentId, locationId, access);
	}

	@GetMapping(value = "/maintenance.csv", produces = CSV)
	@Operation(summary = "The maintenance report as a CSV file.")
	public ResponseEntity<byte[]> maintenanceCsv(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) UUID departmentId, @RequestParam(required = false) UUID locationId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		MaintenanceReport report = this.assets.maintenance(from, to, departmentId, locationId, access);
		return file(ReportCsv.of(report), "maintenance", report.scope(), report.period(), null, access);
	}

	/**
	 * A table as a download. The file is named after the report, what it was narrowed to and
	 * the days it covers, so that two downloads are not mistaken for each other:
	 * {@code civicdesk-cases-ADM-2026-11-25-to-2026-12-24.csv}.
	 *
	 * <p>Numbers that leave the application as a file are written to the audit log: which report,
	 * narrowed to what, and who took it.
	 */
	private ResponseEntity<byte[]> file(CsvTable table, String report, ReportScope scope, ReportPeriod period,
			LocalDate day, InstitutionAccess access) {
		StringBuilder name = new StringBuilder("civicdesk-").append(report);
		StringBuilder said = new StringBuilder(report);
		if (scope != null && scope.department() != null) {
			name.append('-').append(safe(scope.department().code()));
			said.append(", ").append(scope.department().name());
		}
		if (scope != null && scope.location() != null) {
			name.append('-').append(safe(scope.location().code()));
			said.append(", ").append(scope.location().name());
		}
		if (period != null) {
			name.append('-').append(period.from()).append("-to-").append(period.to());
			said.append(", ").append(period.from()).append(" to ").append(period.to());
		}
		if (day != null) {
			name.append('-').append(day);
			said.append(", as of ").append(day);
		}
		this.audit.record(AuditEntry.of(AuditArea.REPORT, "REPORT_DOWNLOADED", null, report, said.toString(),
				access.membershipId()));
		return ResponseEntity.ok()
			.contentType(CSV_UTF8)
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.attachment().filename(name.append(".csv").toString()).build().toString())
			.header(HttpHeaders.CACHE_CONTROL, "no-store")
			.body(table.bytes());
	}

	/** A code as part of a file name: letters, digits and dashes only. */
	private static String safe(String code) {
		return code.replaceAll("[^A-Za-z0-9-]", "_");
	}

}
