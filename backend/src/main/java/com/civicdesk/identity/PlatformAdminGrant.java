package com.civicdesk.identity;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;

/**
 * The record that an account is a Platform Administrator. It is kept apart from the account
 * so that editing an account can never grant platform administration by accident, and so
 * that who granted it, and when it was withdrawn, stays on record.
 */
@Entity
@Table(name = "platform_admin")
class PlatformAdminGrant {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "id", updatable = false, nullable = false)
	private UUID id;

	@Column(name = "user_id", updatable = false, nullable = false)
	private UUID userId;

	@Column(name = "granted_at", updatable = false, nullable = false)
	private Instant grantedAt;

	@Column(name = "granted_by", updatable = false)
	private UUID grantedBy;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	@Column(name = "revoked_by")
	private UUID revokedBy;

	protected PlatformAdminGrant() {
	}

	/**
	 * @param grantedBy the administrator making the grant, or {@code null} when the system
	 * creates the very first administrator
	 */
	static PlatformAdminGrant to(UUID userId, UUID grantedBy) {
		PlatformAdminGrant grant = new PlatformAdminGrant();
		grant.userId = userId;
		grant.grantedBy = grantedBy;
		grant.grantedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
		return grant;
	}

	UUID getId() {
		return this.id;
	}

	UUID getUserId() {
		return this.userId;
	}

	boolean isActive() {
		return this.revokedAt == null;
	}

}
