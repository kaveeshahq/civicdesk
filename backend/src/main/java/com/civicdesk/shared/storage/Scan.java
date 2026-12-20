package com.civicdesk.shared.storage;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.PayloadTooLargeException;

/**
 * What an uploaded file turned out to be, once it was looked at: the scanned copy of a paper
 * document. The same rules apply wherever scans are kept, so they are written once, here.
 *
 * @param fileName the name the file is kept and handed back under, made safe from the name it
 * was uploaded with
 * @param contentType what the file really is, decided from its content
 * @param sha256 the fingerprint of the content, as 64 hexadecimal characters
 */
public record Scan(String fileName, String contentType, long sizeBytes, String sha256) {

	/** The largest file accepted: 10 MB. */
	public static final long MAX_SIZE_BYTES = 10L * 1024 * 1024;

	/**
	 * Looks at an uploaded file and says what it is, after checking that it is one that can be
	 * accepted: not empty, not too big, and really a PDF, JPEG or PNG.
	 * @param uploadedAs the name the file had on the uploader's computer
	 */
	public static Scan inspect(String uploadedAs, byte[] content) {
		if (content.length == 0) {
			throw new InvalidRequestException("file.empty", "The file is empty.");
		}
		requireAcceptableSize(content.length);
		ScanType type = ScanType.detect(content)
			.orElseThrow(() -> new InvalidRequestException("file.type-not-allowed",
					"Only PDF, JPEG and PNG files are accepted. This file is none of those, whatever its name says."));
		return new Scan(type.fileName(uploadedAs), type.mediaType(), content.length, sha256(content));
	}

	public static void requireAcceptableSize(long sizeBytes) {
		if (sizeBytes > MAX_SIZE_BYTES) {
			throw new PayloadTooLargeException("file.too-large",
					"The file is too large. A file can be at most " + size(MAX_SIZE_BYTES) + ".");
		}
	}

	/** A file in a few words, for a history entry: {@code scan.pdf (PDF, 1.2 MB)}. */
	public static String describe(String fileName, String contentType, long sizeBytes) {
		return fileName + " (" + ScanType.labelOf(contentType) + ", " + size(sizeBytes) + ")";
	}

	/** A size the way people say it: {@code 512 bytes}, {@code 340 KB}, {@code 1.2 MB}. */
	public static String size(long bytes) {
		if (bytes < 1024) {
			return bytes + " bytes";
		}
		if (bytes < 1024 * 1024) {
			return Math.round(bytes / 1024.0) + " KB";
		}
		double megabytes = bytes / (1024.0 * 1024.0);
		return (megabytes == Math.rint(megabytes)) ? (long) megabytes + " MB"
				: String.format(Locale.ROOT, "%.1f MB", megabytes);
	}

	private static String sha256(byte[] content) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("Every Java runtime has SHA-256.", ex);
		}
	}

}
