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
 * One person's belonging to one institution. The institution is filled in automatically
 * from the current institution when the membership is created.
 */
@Entity
@Table(name = "institution_membership")
class InstitutionMembership extends InstitutionScopedEntity {

	@Column(name = "user_id", updatable = false, nullable = false)
	private UUID userId;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private MembershipStatus status;

	@Column(name = "invitation_token_hash", length = 64)
	private String invitationTokenHash;

	@Column(name = "invitation_expires_at")
	private Instant invitationExpiresAt;

	@Column(name = "accepted_at")
	private Instant acceptedAt;

	protected InstitutionMembership() {
	}

	static InstitutionMembership invite(UUID userId, String tokenHash, Instant expiresAt) {
		InstitutionMembership membership = new InstitutionMembership();
		membership.userId = userId;
		membership.status = MembershipStatus.INVITED;
		membership.invitationTokenHash = tokenHash;
		membership.invitationExpiresAt = expiresAt;
		return membership;
	}

	/**
	 * Issues a new invitation link, which makes any earlier link worthless. Allowed for
	 * someone still waiting to accept, and for a former member being invited back.
	 */
	void inviteAgain(String tokenHash, Instant expiresAt) {
		if (!canBeInvited()) {
			throw new IllegalStateException("A " + this.status + " member cannot be invited.");
		}
		this.status = MembershipStatus.INVITED;
		this.invitationTokenHash = tokenHash;
		this.invitationExpiresAt = expiresAt;
		this.acceptedAt = null;
	}

	boolean canBeInvited() {
		return this.status == MembershipStatus.INVITED || this.status == MembershipStatus.REMOVED;
	}

	boolean hasUsableInvitation(Instant now) {
		return this.status == MembershipStatus.INVITED && this.invitationExpiresAt != null
				&& now.isBefore(this.invitationExpiresAt);
	}

	/** Turns the invitation into membership. The link cannot be used a second time. */
	void accept(Instant now) {
		if (!hasUsableInvitation(now)) {
			throw new IllegalStateException("There is no usable invitation to accept.");
		}
		this.status = MembershipStatus.ACTIVE;
		this.invitationTokenHash = null;
		this.invitationExpiresAt = null;
		this.acceptedAt = now;
	}

	UUID getUserId() {
		return this.userId;
	}

	MembershipStatus getStatus() {
		return this.status;
	}

	Instant getInvitationExpiresAt() {
		return this.invitationExpiresAt;
	}

}
