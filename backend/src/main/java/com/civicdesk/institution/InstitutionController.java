package com.civicdesk.institution;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import com.civicdesk.shared.security.Authorities;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Institution management for Platform Administrators.
 *
 * <p>Access is checked twice on purpose: by the URL rule in the security configuration, and
 * by the annotation on this class, so that a mistake in either one alone does not open these
 * endpoints.
 */
@RestController
@RequestMapping(InstitutionController.BASE_PATH)
@PreAuthorize("hasAuthority('" + Authorities.PLATFORM_INSTITUTION_MANAGE + "')")
@Tag(name = "Institutions", description = "Platform administration of institutions")
class InstitutionController {

	static final String BASE_PATH = "/api/v1/platform/institutions";

	private final InstitutionService service;

	InstitutionController(InstitutionService service) {
		this.service = service;
	}

	@PostMapping
	@Operation(summary = "Create an institution. It starts as PENDING.")
	public ResponseEntity<InstitutionResponse> create(@Valid @RequestBody CreateInstitutionRequest request) {
		Institution created = this.service.create(request.code(), request.details());
		return ResponseEntity.created(URI.create(BASE_PATH + "/" + created.getId()))
			.body(InstitutionResponse.from(created));
	}

	@GetMapping
	@Operation(summary = "List institutions, optionally filtered by status and by text in the name or code.")
	public PagedModel<InstitutionResponse> list(@RequestParam(required = false) InstitutionStatus status,
			@RequestParam(required = false) String q,
			@PageableDefault(size = 20, sort = "name", direction = Sort.Direction.ASC) Pageable pageable) {
		return new PagedModel<>(this.service.search(status, q, pageable).map(InstitutionResponse::from));
	}

	@GetMapping("/{id}")
	@Operation(summary = "Get one institution.")
	public InstitutionResponse get(@PathVariable UUID id) {
		return InstitutionResponse.from(this.service.get(id));
	}

	@PutMapping("/{id}")
	@Operation(summary = "Replace an institution's details. The code can change only while it is PENDING.")
	public InstitutionResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateInstitutionRequest request) {
		return InstitutionResponse
			.from(this.service.update(id, request.version(), request.code(), request.details()));
	}

	@PostMapping("/{id}/activate")
	@Operation(summary = "Activate a PENDING institution.")
	public InstitutionResponse activate(@PathVariable UUID id) {
		return InstitutionResponse.from(this.service.activate(id));
	}

	@PostMapping("/{id}/suspend")
	@Operation(summary = "Suspend an ACTIVE institution. A reason is required.")
	public InstitutionResponse suspend(@PathVariable UUID id, @Valid @RequestBody StatusChangeReasonRequest request) {
		return InstitutionResponse.from(this.service.suspend(id, request.reason()));
	}

	@PostMapping("/{id}/reinstate")
	@Operation(summary = "Reinstate a SUSPENDED institution.")
	public InstitutionResponse reinstate(@PathVariable UUID id) {
		return InstitutionResponse.from(this.service.reinstate(id));
	}

	@PostMapping("/{id}/deactivate")
	@Operation(summary = "Deactivate an institution permanently. A reason is required.")
	public InstitutionResponse deactivate(@PathVariable UUID id,
			@Valid @RequestBody StatusChangeReasonRequest request) {
		return InstitutionResponse.from(this.service.deactivate(id, request.reason()));
	}

	@GetMapping("/{id}/status-history")
	@Operation(summary = "Every status change of an institution, oldest first.")
	public List<StatusChangeResponse> statusHistory(@PathVariable UUID id) {
		return this.service.statusHistory(id).stream().map(StatusChangeResponse::from).toList();
	}

}
