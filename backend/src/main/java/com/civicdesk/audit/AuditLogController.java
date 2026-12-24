package com.civicdesk.audit;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import com.civicdesk.audit.AuditLogService.AuditLine;
import com.civicdesk.audit.AuditLogService.Filter;
import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.csv.CsvTable;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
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
 * The institution's audit log, for those who answer for the institution. It can be read and
 * taken out as a file; there is nothing here, or anywhere, to change it with.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}")
@PreAuthorize("hasAuthority('" + Authorities.INSTITUTION_AUDIT_VIEW + "')")
@Tag(name = "Audit log", description = "Who did what in the institution, and when. Read-only")
class AuditLogController {

	private static final MediaType CSV_UTF8 = new MediaType("text", "csv", StandardCharsets.UTF_8);

	private final AuditLogService log;

	private final ZoneId timeZone;

	AuditLogController(AuditLogService log, @Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.log = log;
		this.timeZone = ZoneId.of(timeZone);
	}

	@GetMapping("/audit-log")
	@Operation(summary = "The audit log, newest first. Narrow it to a period (from, to: days in Sri Lanka time), to"
			+ " one person (actor: a membership id), to one kind of record (area), to one kind of action, or to"
			+ " one record (subjectId).")
	public PagedModel<AuditLine> search(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) UUID actor, @RequestParam(required = false) AuditArea area,
			@RequestParam(required = false) String action, @RequestParam(required = false) UUID subjectId,
			@PageableDefault(size = 50, sort = AuditLogService.SORT_FIELD,
					direction = Sort.Direction.DESC) Pageable pageable) {
		return new PagedModel<>(
				this.log.search(new Filter(new AuditPeriod(from, to), actor, area, action, subjectId), pageable));
	}

	@GetMapping(value = "/audit-log.csv", produces = "text/csv")
	@Operation(summary = "The same search as a CSV file for a spreadsheet, newest first. Downloading the log is"
			+ " itself written to the log.")
	public ResponseEntity<byte[]> download(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) UUID actor, @RequestParam(required = false) AuditArea area,
			@RequestParam(required = false) String action, @RequestParam(required = false) UUID subjectId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		AuditPeriod period = new AuditPeriod(from, to);
		CsvTable table = this.log.download(new Filter(period, actor, area, action, subjectId), access);
		StringBuilder name = new StringBuilder("civicdesk-audit-log");
		if (from != null || to != null) {
			name.append('-').append((from != null) ? from : "start").append("-to-")
				.append((to != null) ? to : LocalDate.now(this.timeZone));
		}
		else {
			name.append('-').append(LocalDate.now(this.timeZone));
		}
		return ResponseEntity.ok()
			.contentType(CSV_UTF8)
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.attachment().filename(name.append(".csv").toString()).build().toString())
			.header(HttpHeaders.CACHE_CONTROL, "no-store")
			.body(table.bytes());
	}

}
