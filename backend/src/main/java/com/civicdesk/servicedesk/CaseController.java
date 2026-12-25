package com.civicdesk.servicedesk;

import java.net.URI;
import java.util.UUID;

import com.civicdesk.servicedesk.CaseService.CaseFilter;
import com.civicdesk.servicedesk.CaseService.CaseView;
import com.civicdesk.servicedesk.CaseService.TimelineEntry;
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
import org.springframework.http.HttpStatus;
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
			+ " them if you are IT staff. Newest first. open=true leaves out the closed and cancelled ones.")
	public PagedModel<CaseView> list(@RequestParam(required = false) CaseStatus status,
			@RequestParam(required = false) CaseType type, @RequestParam(required = false) CaseCategory category,
			@RequestParam(required = false) CasePriority priority, @RequestParam(required = false) UUID departmentId,
			@RequestParam(required = false) UUID locationId, @RequestParam(required = false) UUID assignedTo,
			@RequestParam(defaultValue = "false") boolean unassigned,
			@RequestParam(defaultValue = "false") boolean mine,
			@RequestParam(defaultValue = "false") boolean open, @RequestParam(required = false) UUID assetId,
			@RequestParam(required = false) String q,
			@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		CaseFilter filter = new CaseFilter(status, type, category, priority, departmentId, locationId, assignedTo,
				unassigned, mine, open, assetId, q);
		return new PagedModel<>(this.cases.search(filter, access, pageable));
	}

	@GetMapping("/{id}")
	@Operation(summary = "Get one case, including the stages it could move to next.")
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

	@PostMapping("/{id}/status")
	@Operation(summary = "Move a case to another stage. For IT staff, except that anyone may withdraw (cancel) a"
			+ " case they reported while nobody has started on it. A case waiting for approval is decided through"
			+ " the approval endpoint instead.")
	public CaseView moveTo(@PathVariable UUID id, @Valid @RequestBody MoveCaseRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.cases.moveTo(id, request.status(), request.note(), request.resolution(), access);
	}

	@PostMapping("/{id}/approval")
	@PreAuthorize("hasAuthority('" + Authorities.INSTITUTION_CASE_APPROVE + "')")
	@Operation(summary = "Approve or refuse a case that is waiting for approval. Approving sends it on to be"
			+ " repaired. Refusing sends dispatched equipment back unrepaired, or closes the case if the"
			+ " equipment never left.")
	public CaseView decideApproval(@PathVariable UUID id, @Valid @RequestBody ApprovalRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.cases.decideApproval(id, request.approved(), request.note(), access);
	}

	@PutMapping("/{id}/assignee")
	@PreAuthorize("hasAuthority('" + Authorities.INSTITUTION_CASE_MANAGE + "')")
	@Operation(summary = "Give a case to a member of IT staff, or leave membershipId out to take it away from"
			+ " whoever has it.")
	public CaseView assign(@PathVariable UUID id, @Valid @RequestBody AssignCaseRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.cases.assign(id, request.membershipId(), access);
	}

	@PutMapping("/{id}/next-action")
	@PreAuthorize("hasAuthority('" + Authorities.INSTITUTION_CASE_MANAGE + "')")
	@Operation(summary = "Say what has to happen next on a case, in a few words, or leave nextAction out to clear"
			+ " it. It is cleared by itself when the case is closed or cancelled.")
	public CaseView changeNextAction(@PathVariable UUID id, @Valid @RequestBody NextActionRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.cases.changeNextAction(id, request.nextAction(), access);
	}

	@PostMapping("/{id}/comments")
	@Operation(summary = "Comment on a case. Anyone who can see the case may, at any stage.")
	public ResponseEntity<TimelineEntry> comment(@PathVariable UUID id, @Valid @RequestBody CommentRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return ResponseEntity.status(HttpStatus.CREATED).body(this.cases.comment(id, request.text(), access));
	}

	@GetMapping("/{id}/timeline")
	@Operation(summary = "Everything that has happened to a case: the report, every move, assignment, change and"
			+ " comment, with who did it and when. Oldest first; sort=occurredAt,desc for newest first.")
	public PagedModel<TimelineEntry> timeline(@PathVariable UUID id,
			@PageableDefault(size = 50, sort = CaseService.TIMELINE_SORT_FIELD,
					direction = Sort.Direction.ASC) Pageable pageable,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return new PagedModel<>(this.cases.timeline(id, access, pageable));
	}

	/**
	 * @param priority {@code NORMAL} if left out
	 * @param departmentId the reporter's own department if left out
	 * @param locationId the reporter's own location if left out
	 * @param assetId the asset in the register the case is about; its description and number are
	 * then copied from the register, whatever was typed
	 */
	record ReportCaseRequest(@NotNull CaseType type, @NotNull CaseCategory category, CasePriority priority,
			@NotBlank @Size(max = 200) String title, @NotBlank @Size(max = 4000) String description,
			@Size(max = 300) String equipmentDescription, @Size(max = 100) String equipmentIdentifier,
			UUID departmentId, UUID locationId, UUID assetId) {

		CaseDetails details() {
			return new CaseDetails(this.category, (this.priority != null) ? this.priority : CasePriority.NORMAL,
					this.title, this.description, this.equipmentDescription, this.equipmentIdentifier,
					this.departmentId, this.locationId, this.assetId);
		}

	}

	/** @param version the version the client last read */
	record ChangeCaseRequest(@NotNull CaseCategory category, @NotNull CasePriority priority,
			@NotBlank @Size(max = 200) String title, @NotBlank @Size(max = 4000) String description,
			@Size(max = 300) String equipmentDescription, @Size(max = 100) String equipmentIdentifier,
			UUID departmentId, UUID locationId, UUID assetId, @NotNull Long version) {

		CaseDetails details() {
			return new CaseDetails(this.category, this.priority, this.title, this.description,
					this.equipmentDescription, this.equipmentIdentifier, this.departmentId, this.locationId,
					this.assetId);
		}

	}

	/**
	 * @param status the stage to move the case to
	 * @param note anything worth recording about the move; required when cancelling
	 * @param resolution what was done; required when resolving or closing, unless already given
	 */
	record MoveCaseRequest(@NotNull CaseStatus status, @Size(max = 4000) String note,
			@Size(max = 2000) String resolution) {
	}

	/** @param note the reason; required when refusing */
	record ApprovalRequest(@NotNull Boolean approved, @Size(max = 1900) String note) {
	}

	/** @param membershipId the IT officer to give the case to, or {@code null} for nobody */
	record AssignCaseRequest(UUID membershipId) {
	}

	/** @param nextAction what has to happen next, or {@code null} or blank for nothing */
	record NextActionRequest(@Size(max = 300) String nextAction) {
	}

	record CommentRequest(@NotBlank @Size(max = 4000) String text) {
	}

}
