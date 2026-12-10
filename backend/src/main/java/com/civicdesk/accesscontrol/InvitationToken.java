package com.civicdesk.accesscontrol;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * The secret carried by an invitation link, in the form {@code <institution id>.<secret>}.
 *
 * <p>The institution id is in the open so that the server knows which institution to look in
 * before it has verified anything; it is not a secret. The second part is 256 random bits.
 * Only a hash of that part is stored, so the database alone is not enough to accept an
 * invitation.
 */
record InvitationToken(UUID institutionId, String secret) {

	private static final SecureRandom RANDOM = new SecureRandom();

	private static final int SECRET_BYTES = 32;

	/** Length of 32 bytes in unpadded URL-safe Base64. */
	private static final int SECRET_LENGTH = 43;

	static InvitationToken generate(UUID institutionId) {
		byte[] bytes = new byte[SECRET_BYTES];
		RANDOM.nextBytes(bytes);
		return new InvitationToken(institutionId, Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
	}

	/** Reads a token from a link. Anything that is not exactly the expected shape is rejected. */
	static Optional<InvitationToken> parse(String value) {
		if (value == null) {
			return Optional.empty();
		}
		int dot = value.indexOf('.');
		if (dot != 36 || value.length() != 36 + 1 + SECRET_LENGTH) {
			return Optional.empty();
		}
		String secret = value.substring(dot + 1);
		if (!secret.matches("[A-Za-z0-9_-]+")) {
			return Optional.empty();
		}
		try {
			return Optional.of(new InvitationToken(UUID.fromString(value.substring(0, dot)), secret));
		}
		catch (IllegalArgumentException ex) {
			return Optional.empty();
		}
	}

	/** The text to put in the invitation link. */
	String value() {
		return this.institutionId + "." + this.secret;
	}

	/** What is stored in the database in place of the secret. */
	String hash() {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(digest.digest(this.secret.getBytes(StandardCharsets.US_ASCII)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 is not available", ex);
		}
	}

	/** Never print the secret, even by accident in a log line. */
	@Override
	public String toString() {
		return "InvitationToken[institutionId=" + this.institutionId + ", secret=<hidden>]";
	}

}
