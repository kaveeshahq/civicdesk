package com.civicdesk.shared.audit;

import java.util.Objects;
import java.util.UUID;

/**
 * One thing that happened on the platform, outside any institution.
 *
 * @param actor the account of whoever did it, or {@code null} when nobody was signed in
 * @param subject what it was done to, or {@code null}
 * @param summary what happened, in a sentence a person can read
 * @param ipAddress where the request came from; given for signing in and out only
 */
public record PlatformAuditEntry(PlatformAuditAction action, UUID actor, Subject subject, String summary,
		String ipAddress) {

	public PlatformAuditEntry {
		Objects.requireNonNull(action, "action");
		Objects.requireNonNull(summary, "summary");
	}

	/** Something done to an institution by a Platform Administrator. */
	public static PlatformAuditEntry institution(PlatformAuditAction action, UUID actor, UUID institutionId,
			String code, String summary) {
		return new PlatformAuditEntry(action, actor, new Subject(SubjectType.INSTITUTION, institutionId, code),
				summary, null);
	}

	/**
	 * Signing in or out, or trying to.
	 * @param actor the account, once it is known to be theirs: {@code null} for an attempt
	 * that failed
	 * @param accountId the account that was named, or {@code null} when there is none by that
	 * address
	 */
	public static PlatformAuditEntry account(PlatformAuditAction action, UUID actor, UUID accountId, String email,
			String summary, String ipAddress) {
		Subject subject = (accountId != null) ? new Subject(SubjectType.ACCOUNT, accountId, email) : null;
		return new PlatformAuditEntry(action, actor, subject, summary, ipAddress);
	}

	public enum SubjectType {

		ACCOUNT, INSTITUTION

	}

	/** @param reference the account's email or the institution's code */
	public record Subject(SubjectType type, UUID id, String reference) {

		public Subject {
			Objects.requireNonNull(type, "type");
			Objects.requireNonNull(id, "id");
		}

	}

}
