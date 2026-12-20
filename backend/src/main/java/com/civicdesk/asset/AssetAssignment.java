package com.civicdesk.asset;

import java.time.LocalDate;
import java.util.UUID;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * One period during which an asset was held by someone. The period without an end is who
 * holds the asset now; the others are who held it before. Together they answer "who had this
 * computer in March".
 *
 * <p>A period is never altered once it has ended, and none is ever deleted. A wrong one is
 * put right by giving the asset to the right holder, which ends it.
 */
@Entity
@Table(name = "asset_assignment")
class AssetAssignment extends InstitutionScopedEntity {

	@Column(name = "asset_id", updatable = false, nullable = false)
	private UUID assetId;

	@Column(name = "holder_membership_id", updatable = false)
	private UUID holderMembershipId;

	@Column(name = "holder_name", updatable = false, length = 200)
	private String holderName;

	@Column(name = "department_id", updatable = false)
	private UUID departmentId;

	@Column(name = "assigned_on", updatable = false, nullable = false)
	private LocalDate assignedOn;

	@Column(name = "assigned_by", updatable = false, nullable = false)
	private UUID assignedBy;

	@Column(name = "note", updatable = false, length = 500)
	private String note;

	@Column(name = "ended_on")
	private LocalDate endedOn;

	@Column(name = "ended_by")
	private UUID endedBy;

	protected AssetAssignment() {
	}

	/**
	 * Starts a period: the asset is given to the holder.
	 * @param assignedOn the day it was given
	 * @param assignedBy the membership of whoever recorded it
	 */
	static AssetAssignment start(UUID assetId, AssetHolder holder, LocalDate assignedOn, String note,
			UUID assignedBy) {
		holder.requireSomebody();
		if (assetId == null || assignedOn == null || assignedBy == null) {
			throw new IllegalArgumentException("An assignment needs the asset, the day and who recorded it.");
		}
		AssetAssignment assignment = new AssetAssignment();
		assignment.assetId = assetId;
		assignment.holderMembershipId = holder.membershipId();
		assignment.holderName = holder.name();
		assignment.departmentId = holder.departmentId();
		assignment.assignedOn = assignedOn;
		assignment.assignedBy = assignedBy;
		assignment.note = AssetDetails.tidy(note);
		return assignment;
	}

	/**
	 * Ends the period: the asset was taken back, given to someone else, or left the institution.
	 * @param endedBy the membership of whoever recorded it
	 */
	void end(LocalDate endedOn, UUID endedBy) {
		if (!isCurrent()) {
			throw new IllegalStateException("This period has already ended.");
		}
		if (endedOn.isBefore(this.assignedOn)) {
			throw new ConflictException("asset.ended-before-assigned",
					"The asset was given out on " + this.assignedOn + ". It cannot have been taken back, passed on or"
							+ " disposed of on " + endedOn + ", before that. Correct whichever is wrong.");
		}
		this.endedOn = endedOn;
		this.endedBy = endedBy;
	}

	boolean isCurrent() {
		return this.endedOn == null;
	}

	AssetHolder getHolder() {
		return new AssetHolder(this.holderMembershipId, this.holderName, this.departmentId);
	}

	UUID getAssetId() {
		return this.assetId;
	}

	UUID getHolderMembershipId() {
		return this.holderMembershipId;
	}

	String getHolderName() {
		return this.holderName;
	}

	UUID getDepartmentId() {
		return this.departmentId;
	}

	LocalDate getAssignedOn() {
		return this.assignedOn;
	}

	UUID getAssignedBy() {
		return this.assignedBy;
	}

	String getNote() {
		return this.note;
	}

	LocalDate getEndedOn() {
		return this.endedOn;
	}

	UUID getEndedBy() {
		return this.endedBy;
	}

}
