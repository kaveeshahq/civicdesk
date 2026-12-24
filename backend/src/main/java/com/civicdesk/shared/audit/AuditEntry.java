package com.civicdesk.shared.audit;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * One thing somebody did, as it is written to the institution's audit log.
 *
 * @param action what was done, in capitals with underscores: {@code STATUS_CHANGED}
 * @param subjectId the record it was done to, or {@code null} where there is none
 * @param reference the record as people quote it (a case number, a member's email), or
 * {@code null}
 * @param summary what happened, in a sentence a person can read
 * @param actor the membership of whoever did it, or {@code null} when it was done by the
 * platform's administration
 */
public record AuditEntry(AuditArea area, String action, UUID subjectId, String reference, String summary,
		UUID actor) {

	public AuditEntry {
		Objects.requireNonNull(area, "area");
		Objects.requireNonNull(action, "action");
		Objects.requireNonNull(summary, "summary");
	}

	/**
	 * An entry whose summary is the action in words, followed by what there is to add:
	 * {@code "Status changed: Reported to In progress"}.
	 * @param detail what to add, or {@code null} for nothing
	 */
	public static AuditEntry of(AuditArea area, Enum<?> action, UUID subjectId, String reference, String detail,
			UUID actor) {
		return of(area, action.name(), subjectId, reference, detail, actor);
	}

	/** As {@link #of(AuditArea, Enum, UUID, String, String, UUID)}, for an action that has no enum. */
	public static AuditEntry of(AuditArea area, String action, UUID subjectId, String reference, String detail,
			UUID actor) {
		String words = words(action);
		boolean more = detail != null && !detail.isBlank();
		return new AuditEntry(area, action, subjectId, reference, more ? words + ": " + detail.strip() : words, actor);
	}

	/** {@code STATUS_CHANGED} as {@code Status changed}. */
	public static String words(String code) {
		String lower = code.replace('_', ' ').toLowerCase(Locale.ROOT);
		return lower.isEmpty() ? lower : Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
	}

	/** An enum constant in words: {@code IN_PROGRESS} as {@code In progress}. */
	public static String words(Enum<?> constant) {
		return words(constant.name());
	}

}
