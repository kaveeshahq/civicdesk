package com.civicdesk.institution;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Rules for an institution's short code, such as {@code BOR} or {@code DS-POLONNARUWA}.
 *
 * <p>A code is 2 to 20 characters: uppercase letters and digits in groups separated by single
 * hyphens, starting with a letter. The same rule is enforced by a database constraint; a test
 * checks that the two agree.
 */
final class InstitutionCode {

	static final int MAX_LENGTH = 20;

	/** The whole rule as one pattern: length 2 to 20, then the shape. */
	static final String REGEX = "^(?=.{2,20}$)[A-Z][A-Z0-9]*(-[A-Z0-9]+)*$";

	static final String RULE = "must be 2 to 20 characters: letters and digits in groups separated by single"
			+ " hyphens, starting with a letter (for example BOR or DS-POLONNARUWA)";

	private static final Pattern PATTERN = Pattern.compile(REGEX);

	private InstitutionCode() {
	}

	/**
	 * Puts user input into the stored form: surrounding spaces removed and letters upper-cased,
	 * so that {@code " bor "} and {@code "BOR"} are the same code. Returns {@code null} for
	 * {@code null}.
	 */
	static String normalize(String raw) {
		return (raw != null) ? raw.strip().toUpperCase(Locale.ROOT) : null;
	}

	/** Whether an already-normalised value is an acceptable code. */
	static boolean isValid(String code) {
		return code != null && PATTERN.matcher(code).matches();
	}

}
