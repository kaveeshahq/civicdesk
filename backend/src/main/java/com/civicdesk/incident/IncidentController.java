package com.civicdesk.incident;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.civicdesk.incident.IncidentService.CurrentIncident;
import com.civicdesk.incident.IncidentService.IncidentFilter;
import com.civicdesk.incident.IncidentService.IncidentView;
import com.civicdesk.incident.IncidentService.LinkedCase;
import com.civicdesk.incident.IncidentService.TimelineEntry;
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
import org.springframework.web.bind.annotation.DeleteMapping;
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
 * The incidents of the institution named in the URL.
 *
 * <p>By the time a method here runs, the security filter has already confirmed that the
 * caller is an active member of that institution and has made it the current one. The
 * annotations below then decide what this member may do: every member may see, in short,
 * what is disrupted right now; those who may see incidents see all of each; and only those
 * who handle them may write one down, change it or move it on.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/incidents")
@Tag(name = "Incidents", description = "Disruptions of IT that affect many people at once")
class IncidentController {

	private static final String VIEW = "hasAuthority('" + Authorities.INSTITUTION_INCIDENT_VIEW + "')";

	private static final String MANAGE = "hasAuthority('" + Authorities.INSTITUTION_INCIDENT_MANAGE + "')";

	private static final String VIEW_CURRENT = "hasAuthority('" + Authorities.INSTITUTION_INCIDENT_VIEW_CURRENT
			+ "')";

	private final IncidentService incidents;

	IncidentController(IncidentService incidents) {
		this.incidents = incidents;
	}

	@PostMapping
	@PreAuthorize(MANAGE)
	@Operation(summary = "Write down an incident. It starts as OPEN, is given the next incident number, and whoever"
			+ " writes it down is responsible for it until it is given to someone else. startedAt is when the"
			+ " disruption began; left out, it is now.")
	public ResponseEntity<IncidentView> record(@PathVariable UUID institutionId,
			@Valid @RequestBody RecordIncidentRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		IncidentView recorded = this.incidents.record(request.details(), access);
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/incidents/" + recorded.id()))
			.body(recorded);
	}

	@GetMapping
	@PreAuthorize(VIEW)
	@Operation(summary = "List incidents, most recently written down first. Can be narrowed by stage, by whether"
			+ " they are still being dealt with (open=true), by category, severity, major, an affected location,"
			+ " the asset at fault, who is responsible, or text in the incident number or the title.")
	public PagedModel<IncidentView> list(@RequestParam(required = false) IncidentStatus status,
			@RequestParam(required = false) Boolean open, @RequestParam(required = false) IncidentCategory category,
			@RequestParam(required = false) IncidentSeverity severity, @RequestParam(required = false) Boolean major,
			@RequestParam(required = false) UUID locationId, @RequestParam(required = false) UUID assetId,
			@RequestParam(required = false) UUID assignedTo, @RequestParam(required = false) String q,
			@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
		return new PagedModel<>(this.incidents.search(
				new IncidentFilter(status, open, category, severity, major, locationId, assetId, assignedTo, q),
				pageable));
	}

	@GetMapping("/current")
	@PreAuthorize(VIEW_CURRENT)
	@Operation(summary = "What is disrupted right now, in short: the incidents that are not yet resolved, with"
			+ " where and since when. Open to every member, so that nobody has to report what is already known."
			+ " Major incidents first, then the most severe.")
	public List<CurrentIncident> current() {
		return this.incidents.current();
	}

	@GetMapping("/{id}")
	@PreAuthorize(VIEW)
	@Operation(summary = "Get one incident.")
	public IncidentView get(@PathVariable UUID id) {
		return this.incidents.get(id);
	}

	@PutMapping("/{id}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Correct an incident. What changed is written to its timeline. Not possible once it is"
			+ " closed or withdrawn.")
	public IncidentView changeDetails(@PathVariable UUID id, @Valid @RequestBody ChangeIncidentRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.incidents.changeDetails(id, request.version(), request.details(), access);
	}

	@PostMapping("/{id}/status")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Move an incident to another stage. MITIGATED needs a note saying what the workaround is,"
			+ " RESOLVED needs the resolution, and going back to INVESTIGATING after either needs a note saying"
			+ " why. restoredAt is when things worked again; left out, it is the time already recorded, or now."
			+ " The cases that are part of the incident are told.")
	public IncidentView moveTo(@PathVariable UUID id, @Valid @RequestBody MoveIncidentRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.incidents.moveTo(id, request.status(), request.note(), request.resolution(), request.restoredAt(),
				access);
	}

	@PutMapping("/{id}/assignee")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Make an active member of IT staff responsible for the incident.")
	public IncidentView assign(@PathVariable UUID id, @Valid @RequestBody AssignIncidentRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.incidents.assign(id, request.membershipId(), access);
	}

	@PostMapping("/{id}/updates")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Add a progress update to the incident's timeline.")
	public ResponseEntity<TimelineEntry> addUpdate(@PathVariable UUID id, @Valid @RequestBody UpdateRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return ResponseEntity.status(HttpStatus.CREATED).body(this.incidents.addUpdate(id, request.text(), access));
	}

	@PostMapping("/{id}/withdraw")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Mark an incident as entered by mistake. It stays on record with the reason, and the cases"
			+ " that were part of it are let go.")
	public IncidentView withdraw(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.incidents.withdraw(id, request.reason(), access);
	}

	@GetMapping("/{id}/timeline")
	@PreAuthorize(VIEW)
	@Operation(summary = "Everything that has happened to an incident: every move, update, change and case, with"
			+ " who did it and when. Oldest first; sort=occurredAt,desc for newest first.")
	public PagedModel<TimelineEntry> timeline(@PathVariable UUID id,
			@PageableDefault(size = 50, sort = IncidentService.TIMELINE_SORT_FIELD,
					direction = Sort.Direction.ASC) Pageable pageable) {
		return new PagedModel<>(this.incidents.timeline(id, pageable));
	}

	@GetMapping("/{id}/cases")
	@PreAuthorize(VIEW)
	@Operation(summary = "The cases that are part of an incident, in the order they were made part of it.")
	public List<LinkedCase> cases(@PathVariable UUID id) {
		return this.incidents.casesOf(id);
	}

	@PutMapping("/{id}/cases/{caseId}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Make a case part of an incident. Both timelines note it. A case is part of at most one"
			+ " incident at a time.")
	public IncidentView linkCase(@PathVariable UUID id, @PathVariable UUID caseId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.incidents.linkCase(id, caseId, access);
	}

	@DeleteMapping("/{id}/cases/{caseId}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Take a case off an incident again. Both timelines note it.")
	public IncidentView unlinkCase(@PathVariable UUID id, @PathVariable UUID caseId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.incidents.unlinkCase(id, caseId, access);
	}

	private static Set<UUID> withoutGaps(Set<UUID> locationIds) {
		return (locationIds != null) ? locationIds.stream().filter(Objects::nonNull).collect(Collectors.toSet())
				: Set.of();
	}

	/**
	 * @param major whether those in charge must be told about it; left out, it is not
	 * @param startedAt when the disruption began; left out, it is now
	 * @param locationIds the locations it affects, if it is tied to any
	 * @param assetId the asset at fault, if one is known
	 */
	record RecordIncidentRequest(@NotBlank @Size(max = 200) String title,
			@NotBlank @Size(max = 4000) String description, @NotNull IncidentCategory category,
			@NotNull IncidentSeverity severity, Boolean major, Instant startedAt,
			@Size(max = 50) Set<UUID> locationIds, UUID assetId) {

		IncidentDetails details() {
			return new IncidentDetails(this.title, this.description, this.category, this.severity,
					Boolean.TRUE.equals(this.major), this.startedAt, withoutGaps(this.locationIds), this.assetId);
		}

	}

	/**
	 * A correction replaces what the incident says: a location or asset that is left out is
	 * taken off.
	 *
	 * @param version the version the caller last read
	 */
	record ChangeIncidentRequest(@NotBlank @Size(max = 200) String title,
			@NotBlank @Size(max = 4000) String description, @NotNull IncidentCategory category,
			@NotNull IncidentSeverity severity, @NotNull Boolean major, @NotNull Instant startedAt,
			@Size(max = 50) Set<UUID> locationIds, UUID assetId, @NotNull Long version) {

		IncidentDetails details() {
			return new IncidentDetails(this.title, this.description, this.category, this.severity, this.major,
					this.startedAt, withoutGaps(this.locationIds), this.assetId);
		}

	}

	/**
	 * @param note what there is to say about the move
	 * @param resolution what put it right; needed to reach RESOLVED
	 * @param restoredAt when things worked again, if not just now
	 */
	record MoveIncidentRequest(@NotNull IncidentStatus status, @Size(max = 2000) String note,
			@Size(max = 4000) String resolution, Instant restoredAt) {
	}

	record AssignIncidentRequest(@NotNull UUID membershipId) {
	}

	record UpdateRequest(@NotBlank @Size(max = 4000) String text) {
	}

	/** @param reason why the incident was entered by mistake */
	record ReasonRequest(@NotBlank @Size(max = 500) String reason) {
	}

}
