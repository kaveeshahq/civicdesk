package com.civicdesk.procurement;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.civicdesk.procurement.ProcurementService.RequestFilter;
import com.civicdesk.procurement.ProcurementService.RequestView;
import com.civicdesk.procurement.ProcurementService.TimelineEntry;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
 * The procurement requests of the institution named in the URL.
 *
 * <p>Everyone who may have anything to do with requests is let in here. Which requests a
 * member sees, and which they may change, is decided request by request: their own, those of
 * their department for a Department Manager, and all of them for those who look after
 * procurement.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/procurement-requests")
@Tag(name = "Procurement requests", description = "Asking for something to be bought, and following what becomes of it")
class ProcurementController {

	/** Anyone who may see some requests. */
	static final String READ = "hasAnyAuthority('" + Authorities.INSTITUTION_PROCUREMENT_REQUEST + "', '"
			+ Authorities.INSTITUTION_PROCUREMENT_VIEW_DEPARTMENT + "', '" + Authorities.INSTITUTION_PROCUREMENT_MANAGE
			+ "')";

	/** Anyone who may write requests or work on them. */
	static final String WRITE = "hasAnyAuthority('" + Authorities.INSTITUTION_PROCUREMENT_REQUEST + "', '"
			+ Authorities.INSTITUTION_PROCUREMENT_MANAGE + "')";

	private final ProcurementService requests;

	ProcurementController(ProcurementService requests) {
		this.requests = requests;
	}

	@PostMapping
	@PreAuthorize(WRITE)
	@Operation(summary = "Start a procurement request. It begins as a DRAFT, is given the next request number, and"
			+ " can be changed freely until it is handed in. Left out, the department is the one the writer is"
			+ " placed in.")
	public ResponseEntity<RequestView> draft(@PathVariable UUID institutionId,
			@Valid @RequestBody DraftRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		RequestView drafted = this.requests.draft(request.details(), lines(request.items()), access);
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/procurement-requests/" + drafted.id()))
			.body(drafted);
	}

	@GetMapping
	@PreAuthorize(READ)
	@Operation(summary = "List the procurement requests the member may see, most recently written first. Can be"
			+ " narrowed by stage, by whether there is still something to do about them (open=true), by whether"
			+ " they wait to be approved or rejected (awaitingDecision=true), by kind, department, who asked (or"
			+ " mine=true), the case it came from, the asset it is about, or text in the request number or the"
			+ " title.")
	public PagedModel<RequestView> list(@RequestParam(required = false) ProcurementStatus status,
			@RequestParam(required = false) Boolean open, @RequestParam(required = false) Boolean awaitingDecision,
			@RequestParam(required = false) ProcurementKind kind, @RequestParam(required = false) UUID departmentId,
			@RequestParam(required = false) UUID requestedBy, @RequestParam(required = false) Boolean mine,
			@RequestParam(required = false) UUID caseId, @RequestParam(required = false) UUID assetId,
			@RequestParam(required = false) String q,
			@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return new PagedModel<>(this.requests.search(
				new RequestFilter(status, open, awaitingDecision, kind, departmentId, requestedBy, mine, caseId,
						assetId, q),
				pageable, access));
	}

	@GetMapping("/{id}")
	@PreAuthorize(READ)
	@Operation(summary = "Get one procurement request, with its items.")
	public RequestView get(@PathVariable UUID id,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.requests.get(id, access);
	}

	@PutMapping("/{id}")
	@PreAuthorize(WRITE)
	@Operation(summary = "Change a draft: what it says and the items it asks for. What changed is written to its"
			+ " timeline. Not possible once it is handed in; send it back to DRAFT first.")
	public RequestView changeDetails(@PathVariable UUID id, @Valid @RequestBody ChangeRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.requests.changeDetails(id, request.version(), request.details(), lines(request.items()), access);
	}

	@PostMapping("/{id}/status")
	@PreAuthorize(WRITE)
	@Operation(summary = "Hand a request in (SUBMITTED, needs at least one item), send it back to be changed"
			+ " (DRAFT, needs a note; also open to whoever is to decide it), cancel it (CANCELLED, needs a note; once"
			+ " approved, only for those who look after procurement) or close it once received (CLOSED, needs a"
			+ " note). Approving, rejecting, ordering and receiving have requests of their own.")
	public RequestView moveTo(@PathVariable UUID id, @Valid @RequestBody MoveRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.requests.moveTo(id, request.status(), request.note(), access);
	}

	@GetMapping("/{id}/timeline")
	@PreAuthorize(READ)
	@Operation(summary = "Everything that has happened to a request: every change, move, quotation and file, with"
			+ " who did it and when. Oldest first; sort=occurredAt,desc for newest first.")
	public PagedModel<TimelineEntry> timeline(@PathVariable UUID id,
			@PageableDefault(size = 50, sort = ProcurementService.TIMELINE_SORT_FIELD,
					direction = Sort.Direction.ASC) Pageable pageable,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return new PagedModel<>(this.requests.timeline(id, pageable, access));
	}

	private static List<ItemLine> lines(List<ItemRequest> items) {
		return (items != null) ? items.stream().map(ItemRequest::line).toList() : List.of();
	}

	/**
	 * @param quantity how many
	 * @param estimatedUnitPrice what one is thought to cost, in rupees
	 */
	record ItemRequest(@NotBlank @Size(max = 500) String description,
			@NotNull @Min(1) @Max(1_000_000) Integer quantity,
			@NotNull @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal estimatedUnitPrice) {

		ItemLine line() {
			return new ItemLine(this.description, this.quantity, this.estimatedUnitPrice);
		}

	}

	/**
	 * @param justification why it is needed
	 * @param departmentId the department it is for; left out, the one the writer is placed in
	 * @param neededBy the day it is needed by, if there is one
	 * @param caseId the case it came from, if any
	 * @param assetId the asset being repaired or replaced, if any
	 * @param items what is asked for, line by line; may be added later, but before handing in
	 */
	record DraftRequest(@NotNull ProcurementKind kind, @NotBlank @Size(max = 200) String title,
			@NotBlank @Size(max = 4000) String justification, UUID departmentId, LocalDate neededBy, UUID caseId,
			UUID assetId, @Size(max = ProcurementItem.MAX_PER_REQUEST) List<@NotNull @Valid ItemRequest> items) {

		ProcurementDetails details() {
			return new ProcurementDetails(this.kind, this.title, this.justification, this.departmentId,
					this.neededBy, this.caseId, this.assetId);
		}

	}

	/**
	 * A change replaces what the draft says: a day, case or asset that is left out is taken
	 * off, and the items become exactly those sent. Only the department stays when left out.
	 *
	 * @param version the version the caller last read
	 */
	record ChangeRequest(@NotNull ProcurementKind kind, @NotBlank @Size(max = 200) String title,
			@NotBlank @Size(max = 4000) String justification, UUID departmentId, LocalDate neededBy, UUID caseId,
			UUID assetId, @Size(max = ProcurementItem.MAX_PER_REQUEST) List<@NotNull @Valid ItemRequest> items,
			@NotNull Long version) {

		ProcurementDetails details() {
			return new ProcurementDetails(this.kind, this.title, this.justification, this.departmentId,
					this.neededBy, this.caseId, this.assetId);
		}

	}

	/** @param note what there is to say about the move; needed to send back or cancel */
	record MoveRequest(@NotNull ProcurementStatus status, @Size(max = 500) String note) {
	}

}
