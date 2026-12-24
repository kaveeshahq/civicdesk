package com.civicdesk.organization;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

import com.civicdesk.organization.LocationService.LocationDetails;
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
 * The locations of the institution named in the URL. Access works exactly as for
 * {@link DepartmentController}: any member may look, only someone who manages the
 * institution's structure may change.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/locations")
@Tag(name = "Locations", description = "The places an institution operates from")
class LocationController {

	private static final String VIEW = "hasAuthority('" + Authorities.INSTITUTION_STRUCTURE_VIEW + "')";

	private static final String MANAGE = "hasAuthority('" + Authorities.INSTITUTION_STRUCTURE_MANAGE + "')";

	private final LocationService service;

	LocationController(LocationService service) {
		this.service = service;
	}

	@PostMapping
	@PreAuthorize(MANAGE)
	@Operation(summary = "Create a location.")
	public ResponseEntity<LocationResponse> create(@PathVariable UUID institutionId,
			@Valid @RequestBody CreateLocationRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		Location created = this.service.create(request.details(), access.membershipId());
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/locations/" + created.getId()))
			.body(LocationResponse.from(created));
	}

	@GetMapping
	@PreAuthorize(VIEW)
	@Operation(summary = "List locations, optionally only active or inactive ones, or those matching some text.")
	public PagedModel<LocationResponse> list(@RequestParam(required = false) Boolean active,
			@RequestParam(required = false) String q,
			@PageableDefault(size = 20, sort = "name", direction = Sort.Direction.ASC) Pageable pageable) {
		return new PagedModel<>(this.service.search(active, q, pageable).map(LocationResponse::from));
	}

	@GetMapping("/{id}")
	@PreAuthorize(VIEW)
	@Operation(summary = "Get one location.")
	public LocationResponse get(@PathVariable UUID id) {
		return LocationResponse.from(this.service.get(id));
	}

	@PutMapping("/{id}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Replace a location's details.")
	public LocationResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateLocationRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return LocationResponse
			.from(this.service.update(id, request.version(), request.details(), access.membershipId()));
	}

	@PostMapping("/{id}/deactivate")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Mark a location as no longer in use. It is kept, not deleted.")
	public LocationResponse deactivate(@PathVariable UUID id,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return LocationResponse.from(this.service.deactivate(id, access.membershipId()));
	}

	@PostMapping("/{id}/reactivate")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Bring a deactivated location back into use.")
	public LocationResponse reactivate(@PathVariable UUID id,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return LocationResponse.from(this.service.reactivate(id, access.membershipId()));
	}

	record CreateLocationRequest(
			@NotNull @Pattern(regexp = UnitCode.REGEX, message = UnitCode.RULE) String code,
			@NotBlank @Size(max = 200) String name, @Size(max = 200) String nameSi, @Size(max = 200) String nameTa,
			@NotNull LocationType type, @Size(max = 500) String address, @Size(max = 100) String district,
			@Size(max = 30) String contactPhone) {

		CreateLocationRequest {
			code = UnitCode.normalize(code);
		}

		LocationDetails details() {
			return new LocationDetails(this.code, this.name, this.nameSi, this.nameTa, this.type, this.address,
					this.district, this.contactPhone);
		}

	}

	/** @param version the version the client last read */
	record UpdateLocationRequest(
			@NotNull @Pattern(regexp = UnitCode.REGEX, message = UnitCode.RULE) String code,
			@NotBlank @Size(max = 200) String name, @Size(max = 200) String nameSi, @Size(max = 200) String nameTa,
			@NotNull LocationType type, @Size(max = 500) String address, @Size(max = 100) String district,
			@Size(max = 30) String contactPhone, @NotNull Long version) {

		UpdateLocationRequest {
			code = UnitCode.normalize(code);
		}

		LocationDetails details() {
			return new LocationDetails(this.code, this.name, this.nameSi, this.nameTa, this.type, this.address,
					this.district, this.contactPhone);
		}

	}

	record LocationResponse(UUID id, String code, String name, String nameSi, String nameTa, LocationType type,
			String address, String district, String contactPhone, boolean active, long version, Instant createdAt,
			Instant updatedAt) {

		static LocationResponse from(Location location) {
			return new LocationResponse(location.getId(), location.getCode(), location.getName(),
					location.getNameSi(), location.getNameTa(), location.getType(), location.getAddress(),
					location.getDistrict(), location.getContactPhone(), location.isActive(), location.getVersion(),
					location.getCreatedAt(), location.getUpdatedAt());
		}

	}

}
