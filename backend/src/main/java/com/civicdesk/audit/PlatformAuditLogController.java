package com.civicdesk.audit;

import java.time.LocalDate;
import java.util.UUID;

import com.civicdesk.audit.PlatformAuditLogService.PlatformAuditLine;
import com.civicdesk.shared.audit.PlatformAuditAction;
import com.civicdesk.shared.security.Authorities;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The platform's own audit log, for Platform Administrators. */
@RestController
@RequestMapping("/api/v1/platform/audit-log")
@PreAuthorize("hasAuthority('" + Authorities.PLATFORM_AUDIT_VIEW + "')")
@Tag(name = "Platform audit log",
		description = "Signing in and out, and what Platform Administrators did. Nothing of any institution's"
				+ " records. Read-only")
class PlatformAuditLogController {

	private final PlatformAuditLogService log;

	PlatformAuditLogController(PlatformAuditLogService log) {
		this.log = log;
	}

	@GetMapping
	@Operation(summary = "The platform's audit log, newest first. Narrow it to a period (from, to: days in Sri"
			+ " Lanka time), to one kind of action, or to one account or institution (subjectId, or reference:"
			+ " the account's email or the institution's code).")
	public PagedModel<PlatformAuditLine> search(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) PlatformAuditAction action,
			@RequestParam(required = false) UUID subjectId, @RequestParam(required = false) String reference,
			@PageableDefault(size = 50, sort = PlatformAuditLogService.SORT_FIELD,
					direction = Sort.Direction.DESC) Pageable pageable) {
		return new PagedModel<>(this.log.search(new AuditPeriod(from, to), action, subjectId, reference, pageable));
	}

}
