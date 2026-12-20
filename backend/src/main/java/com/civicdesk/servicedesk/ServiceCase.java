package com.civicdesk.servicedesk;

import java.time.Instant;
import java.util.Objects;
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

	@Column(name = "asset_id")
	private UUID assetId;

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

	/**
	 * Moves the case to another stage. Whether that move is allowed is decided by
	 * {@link CaseWorkflow}; this method applies it.
	 * @param resolution what was done, when the case is being resolved or closed; ignored if
	 * blank, so an account already given is kept
	 * @return the stage the case was in before
	 */
	CaseStatus moveTo(CaseStatus target, boolean dispatched, String resolution, Instant now) {
		CaseWorkflow.requireAllowed(this.type, this.status, target, dispatched);
		boolean finishing = target == CaseStatus.RESOLVED || target == CaseStatus.CLOSED;
		if (finishing && resolution != null && !resolution.isBlank()) {
			this.resolution = resolution.strip();
		}
		if (finishing && this.resolution == null) {
			throw new ConflictException("case.resolution-required",
					"Say what was done before marking the case " + target + ".");
		}
		if (this.status == CaseStatus.RESOLVED && target == CaseStatus.IN_PROGRESS) {
			// Taken up again because the fix did not hold: the earlier account no longer
			// describes how the case ended. It stays in the case's history.
			this.resolution = null;
		}
		CaseStatus previous = this.status;
		this.status = target;
		this.closedAt = (target == CaseStatus.CLOSED) ? now : null;
		if (target.isFinal()) {
			// Nothing is left to do on a finished case.
			this.nextAction = null;
		}
		return previous;
	}

	/**
	 * Says what has to happen next on the case, in a few words, or clears it.
	 * @param nextAction the note, or {@code null} or blank for none
	 * @return whether this changed anything
	 */
	boolean changeNextAction(String nextAction) {
		if (this.status.isFinal()) {
			throw new ConflictException("case.finished",
					"A case that is " + this.status + " has nothing left to do.");
		}
		String cleaned = (nextAction == null || nextAction.isBlank()) ? null : nextAction.strip();
		if (Objects.equals(cleaned, this.nextAction)) {
			return false;
		}
		this.nextAction = cleaned;
		return true;
	}

	/**
	 * Gives the case to an IT officer, or to nobody.
	 * @param membershipId the officer's membership, or {@code null} to leave it unassigned
	 * @return who had it before, or {@code null}
	 */
	UUID assignTo(UUID membershipId) {
		if (this.status.isFinal()) {
			throw new ConflictException("case.finished",
					"A case that is " + this.status + " can no longer be assigned.");
		}
		UUID previous = this.assignedTo;
		this.assignedTo = membershipId;
		return previous;
	}

	private void apply(CaseDetails details) {
		this.category = details.category();
		this.priority = details.priority();
		this.title = details.title();
		this.description = details.description();
		this.equipmentDescription = details.equipmentDescription();
		this.equipmentIdentifier = details.equipmentIdentifier();
		this.assetId = details.assetId();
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

	/** The asset in the register the case is about, or {@code null}. */
	UUID getAssetId() {
		return this.assetId;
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
