package com.civicdesk.incident;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Counts incidents for reports. */
@Service
class IncidentFiguresService implements IncidentFigures {

	private final IncidentRepository incidents;

	IncidentFiguresService(IncidentRepository incidents) {
		this.incidents = incidents;
	}

	@Override
	@Transactional(readOnly = true)
	public IncidentSummary summary() {
		return new IncidentSummary(this.incidents.countByStatusIn(IncidentStatus.current()),
				this.incidents.countByStatusInAndMajorTrue(IncidentStatus.current()));
	}

}
