package com.civicdesk.organization;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Rules for the short code of a department or location, such as {@code IT},
 * {@code FINANCE} or {@code CENTRE-POLONNARUWA}.
 *
 * <p>A code is 2 to 20 characters: uppercase letters and digits in groups separated by single
 * hyphens, starting with a letter. It is unique within an institution. The same rule is
 * enforced by database constraints.
 */
final class UnitCode {

	static final int MAX_LENGTH = 20;

	/** The whole rule as one pattern: length 2 to 20, then the shape. */
	static final String REGEX = "^(?=.{2,20}$)[A-Z][A-Z0-9]*(-[A-Z0-9]+)*$";

	static final String RULE = "must be 2 to 20 characters: letters and digits in groups separated by single"
			+ " hyphens, starting with a letter (for example IT or CENTRE-POLONNARUWA)";

	private static final Pattern PATTERN = Pattern.compile(REGEX);

	private UnitCode() {
	}

	/** Puts user input into the stored form: trimmed and upper-cased. */
	static String normalize(String raw) {
		return (raw != null) ? raw.strip().toUpperCase(Locale.ROOT) : null;
	}

	static boolean isValid(String code) {
		return code != null && PATTERN.matcher(code).matches();
	}

	static String requireValid(String raw) {
		String code = normalize(raw);
		if (!isValid(code)) {
			throw new IllegalArgumentException("Code " + RULE);
		}
		return code;
	}

}
