package com.civicdesk.organization;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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
 * The departments of the institution named in the URL.
 *
 * <p>By the time a method here runs, the security filter has already confirmed that the
 * caller is an active member of that institution and has made it the current one. The
 * annotations below then decide what this member may do: any member may look, only someone
 * who manages the institution's structure may change.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/departments")
@Tag(name = "Departments", description = "The departments of an institution")
class DepartmentController {

	private static final String VIEW = "hasAuthority('" + Authorities.INSTITUTION_STRUCTURE_VIEW + "')";

	private static final String MANAGE = "hasAuthority('" + Authorities.INSTITUTION_STRUCTURE_MANAGE + "')";

	private final DepartmentService service;

	DepartmentController(DepartmentService service) {
		this.service = service;
	}

	@PostMapping
	@PreAuthorize(MANAGE)
	@Operation(summary = "Create a department.")
	public ResponseEntity<DepartmentResponse> create(@PathVariable UUID institutionId,
			@Valid @RequestBody CreateDepartmentRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		Department created = this.service.create(request.code(), request.name(), request.nameSi(), request.nameTa(),
				access.membershipId());
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/departments/" + created.getId()))
			.body(DepartmentResponse.from(created));
	}

	@GetMapping
	@PreAuthorize(VIEW)
	@Operation(summary = "List departments, optionally only active or inactive ones, or those matching some text.")
	public PagedModel<DepartmentResponse> list(@RequestParam(required = false) Boolean active,
			@RequestParam(required = false) String q,
			@PageableDefault(size = 20, sort = "name", direction = Sort.Direction.ASC) Pageable pageable) {
		return new PagedModel<>(this.service.search(active, q, pageable).map(DepartmentResponse::from));
	}

	@GetMapping("/{id}")
	@PreAuthorize(VIEW)
	@Operation(summary = "Get one department.")
	public DepartmentResponse get(@PathVariable UUID id) {
		return DepartmentResponse.from(this.service.get(id));
	}

	@PutMapping("/{id}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Replace a department's details.")
	public DepartmentResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateDepartmentRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return DepartmentResponse.from(this.service.update(id, request.version(), request.code(), request.name(),
				request.nameSi(), request.nameTa(), access.membershipId()));
	}

	@PostMapping("/{id}/deactivate")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Mark a department as no longer in use. It is kept, not deleted.")
	public DepartmentResponse deactivate(@PathVariable UUID id,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return DepartmentResponse.from(this.service.deactivate(id, access.membershipId()));
	}

	@PostMapping("/{id}/reactivate")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Bring a deactivated department back into use.")
	public DepartmentResponse reactivate(@PathVariable UUID id,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return DepartmentResponse.from(this.service.reactivate(id, access.membershipId()));
	}

	record CreateDepartmentRequest(
			@NotNull @Pattern(regexp = UnitCode.REGEX, message = UnitCode.RULE) String code,
			@NotBlank @Size(max = 200) String name, @Size(max = 200) String nameSi,
			@Size(max = 200) String nameTa) {

		/** The code is put into its stored form first, so "it" is accepted and checked as "IT". */
		CreateDepartmentRequest {
			code = UnitCode.normalize(code);
		}

	}

	/** @param version the version the client last read */
	record UpdateDepartmentRequest(
			@NotNull @Pattern(regexp = UnitCode.REGEX, message = UnitCode.RULE) String code,
			@NotBlank @Size(max = 200) String name, @Size(max = 200) String nameSi, @Size(max = 200) String nameTa,
			@NotNull Long version) {

		UpdateDepartmentRequest {
			code = UnitCode.normalize(code);
		}

	}

	record DepartmentResponse(UUID id, String code, String name, String nameSi, String nameTa, boolean active,
			long version, Instant createdAt, Instant updatedAt) {

		static DepartmentResponse from(Department department) {
			return new DepartmentResponse(department.getId(), department.getCode(), department.getName(),
					department.getNameSi(), department.getNameTa(), department.isActive(), department.getVersion(),
					department.getCreatedAt(), department.getUpdatedAt());
		}

	}

}
