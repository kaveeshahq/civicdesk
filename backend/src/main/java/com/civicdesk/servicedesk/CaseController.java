package com.civicdesk.servicedesk;

import java.net.URI;
import java.util.UUID;

import com.civicdesk.servicedesk.CaseService.CaseFilter;
import com.civicdesk.servicedesk.CaseService.CaseView;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The IT cases of the institution named in the URL.
 *
 * <p>Every member may report a case and use these endpoints. What each of them finds here
 * differs: the service shows a person only the cases they are allowed to see, and decides
 * whether they may change one. That is why every method passes the caller's
 * {@link InstitutionAccess} along.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/cases")
@PreAuthorize("hasAuthority('" + Authorities.INSTITUTION_CASE_REPORT + "')")
@Tag(name = "Cases", description = "IT service requests and equipment repairs")
class CaseController {

	private final CaseService cases;

	CaseController(CaseService cases) {
		this.cases = cases;
	}

	@PostMapping
	@Operation(summary = "Report a case. It starts as REPORTED and is given the next case number.")
	public ResponseEntity<CaseView> report(@PathVariable UUID institutionId,
			@Valid @RequestBody ReportCaseRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		CaseView reported = this.cases.report(request.type(), request.details(), access);
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/cases/" + reported.id()))
			.body(reported);
	}

	@GetMapping
	@Operation(summary = "List the cases you may see: your own, your department's if you manage one, or all of"
			+ " them if you are IT staff. Newest first.")
	public PagedModel<CaseView> list(@RequestParam(required = false) CaseStatus status,
			@RequestParam(required = false) CaseType type, @RequestParam(required = false) CaseCategory category,
			@RequestParam(required = false) CasePriority priority, @RequestParam(required = false) UUID departmentId,
			@RequestParam(required = false) UUID locationId, @RequestParam(defaultValue = "false") boolean mine,
			@RequestParam(required = false) String q,
			@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		CaseFilter filter = new CaseFilter(status, type, category, priority, departmentId, locationId, mine, q);
		return new PagedModel<>(this.cases.search(filter, access, pageable));
	}

	@GetMapping("/{id}")
	@Operation(summary = "Get one case.")
	public CaseView get(@PathVariable UUID id,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.cases.get(id, access);
	}

	@PutMapping("/{id}")
	@Operation(summary = "Correct a case's details. IT staff may until the case is finished; the person who"
			+ " reported it may until IT staff have started on it.")
	public CaseView changeDetails(@PathVariable UUID id, @Valid @RequestBody ChangeCaseRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.cases.changeDetails(id, request.version(), request.details(), access);
	}

	/**
	 * @param priority {@code NORMAL} if left out
	 * @param departmentId the reporter's own department if left out
	 * @param locationId the reporter's own location if left out
	 */
	record ReportCaseRequest(@NotNull CaseType type, @NotNull CaseCategory category, CasePriority priority,
			@NotBlank @Size(max = 200) String title, @NotBlank @Size(max = 4000) String description,
			@Size(max = 300) String equipmentDescription, @Size(max = 100) String equipmentIdentifier,
			UUID departmentId, UUID locationId) {

		CaseDetails details() {
			return new CaseDetails(this.category, (this.priority != null) ? this.priority : CasePriority.NORMAL,
					this.title, this.description, this.equipmentDescription, this.equipmentIdentifier,
					this.departmentId, this.locationId);
		}

	}

	/** @param version the version the client last read */
	record ChangeCaseRequest(@NotNull CaseCategory category, @NotNull CasePriority priority,
			@NotBlank @Size(max = 200) String title, @NotBlank @Size(max = 4000) String description,
			@Size(max = 300) String equipmentDescription, @Size(max = 100) String equipmentIdentifier,
			UUID departmentId, UUID locationId, @NotNull Long version) {

		CaseDetails details() {
			return new CaseDetails(this.category, this.priority, this.title, this.description,
					this.equipmentDescription, this.equipmentIdentifier, this.departmentId, this.locationId);
		}

	}

}
