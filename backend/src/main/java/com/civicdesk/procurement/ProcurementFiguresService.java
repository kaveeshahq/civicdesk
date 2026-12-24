package com.civicdesk.procurement;

import java.util.Collection;
import java.util.EnumSet;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Counts procurement requests for reports. */
@Service
class ProcurementFiguresService implements ProcurementFigures {

	private final ProcurementRequestRepository requests;

	ProcurementFiguresService(ProcurementRequestRepository requests) {
		this.requests = requests;
	}

	@Override
	@Transactional(readOnly = true)
	public ProcurementSummary summary(UUID departmentId) {
		return new ProcurementSummary(
				count(EnumSet.of(ProcurementStatus.SUBMITTED, ProcurementStatus.DEPARTMENT_APPROVED), departmentId),
				count(EnumSet.of(ProcurementStatus.APPROVED), departmentId),
				count(EnumSet.of(ProcurementStatus.ORDERED), departmentId));
	}

	private long count(Collection<ProcurementStatus> statuses, UUID departmentId) {
		return (departmentId != null) ? this.requests.countByStatusInAndDepartmentId(statuses, departmentId)
				: this.requests.countByStatusIn(statuses);
	}

}
