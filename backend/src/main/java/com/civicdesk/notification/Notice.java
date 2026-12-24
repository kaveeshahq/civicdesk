package com.civicdesk.notification;

import java.util.Objects;
import java.util.UUID;

/**
 * What is to be said, and about which record. The same notice goes to everyone it is sent to.
 *
 * @param subject the kind of record it is about
 * @param subjectId the record, so a screen can take the reader to it
 * @param reference the record as people quote it, such as {@code IT-2026-0042}
 * @param partId the part of the record it is about, where a record holds several things that
 * can each wait, such as one corrective action of a problem; otherwise {@code null}
 * @param message one or two plain sentences. It is shown to people who may see the record, so
 * it may quote from it; what does not fit is cut off.
 */
public record Notice(NotificationKind kind, NotificationSubject subject, UUID subjectId, String reference,
		UUID partId, String message) {

	static final int MESSAGE_LENGTH = 500;

	static final int REFERENCE_LENGTH = 50;

	public Notice {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(subject, "subject");
		Objects.requireNonNull(subjectId, "subjectId");
		reference = cut(require(reference, "reference"), REFERENCE_LENGTH);
		message = cut(require(message, "message"), MESSAGE_LENGTH);
	}

	/** A notice about a record as a whole. */
	public Notice(NotificationKind kind, NotificationSubject subject, UUID subjectId, String reference,
			String message) {
		this(kind, subject, subjectId, reference, null, message);
	}

	private static String require(String text, String what) {
		if (text == null || text.isBlank()) {
			throw new IllegalArgumentException("A notice needs a " + what);
		}
		return text.strip();
	}

	private static String cut(String text, int length) {
		return (text.length() > length) ? text.substring(0, length - 1) + "…" : text;
	}

}
