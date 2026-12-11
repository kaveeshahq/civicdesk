package com.civicdesk.servicedesk;

import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * An IT case. All rules about what may change, and when, live in this class.
 *
 * <p>People are referred to by their membership of the institution, not by their account,
 * so a case can only ever point at members of its own institution.
 */
@Entity
@Table(name = "service_case")
class ServiceCase extends InstitutionScopedEntity {

	@Column(name = "case_number", updatable = false, nullable = false, length = 20)
	private String caseNumber;

	@Enumerated(EnumType.STRING)
	@Column(name = "case_type", updatable = false, nullable = false, length = 30)
	private CaseType type;

	@Enumerated(EnumType.STRING)
	@Column(name = "category", nullable = false, length = 30)
	private CaseCategory category;

	@Enumerated(EnumType.STRING)
	@Column(name = "priority", nullable = false, length = 10)
	private CasePriority priority;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 30)
	private CaseStatus status;

	@Column(name = "title", nullable = false, length = 200)
	private String title;

	@Column(name = "description", nullable = false, length = 4000)
	private String description;

	@Column(name = "equipment_description", length = 300)
	private String equipmentDescription;

	@Column(name = "equipment_identifier", length = 100)
	private String equipmentIdentifier;

	@Column(name = "reported_by", updatable = false, nullable = false)
	private UUID reportedBy;

	@Column(name = "assigned_to")
	private UUID assignedTo;

	@Column(name = "department_id")
	private UUID departmentId;

	@Column(name = "location_id")
	private UUID locationId;

	@Column(name = "next_action", length = 300)
	private String nextAction;

	@Column(name = "resolution", length = 2000)
	private String resolution;

	@Column(name = "closed_at")
	private Instant closedAt;

	protected ServiceCase() {
	}

	/** A new case always starts as {@link CaseStatus#REPORTED}. */
	static ServiceCase report(String caseNumber, CaseType type, CaseDetails details, UUID reportedBy) {
		ServiceCase serviceCase = new ServiceCase();
		serviceCase.caseNumber = caseNumber;
		serviceCase.type = type;
		serviceCase.status = CaseStatus.REPORTED;
		serviceCase.reportedBy = reportedBy;
		serviceCase.apply(details);
		return serviceCase;
	}

	/** Corrects the details. Not possible once the case is closed or cancelled. */
	void changeDetails(CaseDetails details) {
		if (this.status.isFinal()) {
			throw new ConflictException("case.finished",
					"A case that is " + this.status + " can no longer be changed.");
		}
		apply(details);
	}

	private void apply(CaseDetails details) {
		this.category = details.category();
		this.priority = details.priority();
		this.title = details.title();
		this.description = details.description();
		this.equipmentDescription = details.equipmentDescription();
		this.equipmentIdentifier = details.equipmentIdentifier();
		this.departmentId = details.departmentId();
		this.locationId = details.locationId();
	}

	String getCaseNumber() {
		return this.caseNumber;
	}

	CaseType getType() {
		return this.type;
	}

	CaseCategory getCategory() {
		return this.category;
	}

	CasePriority getPriority() {
		return this.priority;
	}

	CaseStatus getStatus() {
		return this.status;
	}

	String getTitle() {
		return this.title;
	}

	String getDescription() {
		return this.description;
	}

	String getEquipmentDescription() {
		return this.equipmentDescription;
	}

	String getEquipmentIdentifier() {
		return this.equipmentIdentifier;
	}

	UUID getReportedBy() {
		return this.reportedBy;
	}

	UUID getAssignedTo() {
		return this.assignedTo;
	}

	UUID getDepartmentId() {
		return this.departmentId;
	}

	UUID getLocationId() {
		return this.locationId;
	}

	String getNextAction() {
		return this.nextAction;
	}

	String getResolution() {
		return this.resolution;
	}

	Instant getClosedAt() {
		return this.closedAt;
	}

}
