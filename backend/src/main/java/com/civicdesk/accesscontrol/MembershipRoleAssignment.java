package com.civicdesk.accesscontrol;

import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * The fact that a member holds a role. Taking the role away marks this record as revoked
 * instead of deleting it, so the history of who held which role is kept.
 */
@Entity
@Table(name = "institution_membership_role")
class MembershipRoleAssignment extends InstitutionScopedEntity {

	@Column(name = "membership_id", updatable = false, nullable = false)
	private UUID membershipId;

	@Enumerated(EnumType.STRING)
	@Column(name = "role_code", updatable = false, nullable = false, length = 40)
	private InstitutionRole role;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	@Column(name = "revoked_by")
	private UUID revokedBy;

	protected MembershipRoleAssignment() {
	}

	static MembershipRoleAssignment of(UUID membershipId, InstitutionRole role) {
		MembershipRoleAssignment assignment = new MembershipRoleAssignment();
		assignment.membershipId = membershipId;
		assignment.role = role;
		return assignment;
	}

	/** Takes the role away, keeping the record of who held it and who withdrew it. */
	void revoke(Instant now, UUID revokedBy) {
		if (this.revokedAt == null) {
			this.revokedAt = now;
			this.revokedBy = revokedBy;
		}
	}

	UUID getMembershipId() {
		return this.membershipId;
	}

	InstitutionRole getRole() {
		return this.role;
	}

	boolean isActive() {
		return this.revokedAt == null;
	}

}
