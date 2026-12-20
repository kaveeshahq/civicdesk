package com.civicdesk.incident;

import java.util.UUID;

import com.civicdesk.incident.IncidentService.CurrentIncident;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The incident a case is part of, for the people who follow that case.
 *
 * <p>Whether the caller may see the case is decided by the cases module; someone who may not
 * is told the case does not exist. What they are shown of the incident is deliberately brief:
 * enough to know that their trouble is part of something bigger, and how that stands.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/cases/{caseId}/incident")
@PreAuthorize("hasAuthority('" + Authorities.INSTITUTION_CASE_REPORT + "')")
@Tag(name = "Incidents", description = "Disruptions of IT that affect many people at once")
class CaseIncidentController {

	private final IncidentService incidents;

	CaseIncidentController(IncidentService incidents) {
		this.incidents = incidents;
	}

	@GetMapping
	@Operation(summary = "The incident a case is part of, in short: its number, title, severity, stage, where and"
			+ " since when. 204 when the case is part of none. Open to anyone who can see the case.")
	public ResponseEntity<CurrentIncident> get(@PathVariable UUID caseId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.incidents.incidentOfCase(caseId, access)
			.map(ResponseEntity::ok)
			.orElseGet(() -> ResponseEntity.noContent().build());
	}

}
