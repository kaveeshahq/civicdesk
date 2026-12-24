package com.civicdesk.reporting;

import java.util.Locale;

/** Turns the names the API uses for stages and kinds into words a person reads. */
final class Words {

	private Words() {
	}

	/** {@code AWAITING_APPROVAL} becomes {@code Awaiting approval}. */
	static String of(String code) {
		String words = code.toLowerCase(Locale.ROOT).replace('_', ' ');
		return Character.toUpperCase(words.charAt(0)) + words.substring(1);
	}

}
