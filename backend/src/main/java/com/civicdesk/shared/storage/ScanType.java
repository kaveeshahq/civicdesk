package com.civicdesk.shared.storage;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * The kinds of file accepted as the scanned copy of a paper document, such as a letter or a
 * signed handover note.
 *
 * <p>What a file is, is decided by looking at how its content begins, never by the name or
 * the content type the sender gave it: both are easily wrong, and a file dressed up as a
 * picture must not be stored and later handed out as one.
 */
public enum ScanType {

	PDF("application/pdf", "pdf", "PDF", new int[] { 0x25, 0x50, 0x44, 0x46, 0x2D }),

	JPEG("image/jpeg", "jpg", "JPEG image", new int[] { 0xFF, 0xD8, 0xFF }),

	PNG("image/png", "png", "PNG image", new int[] { 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A });

	/** Endings that are replaced by the right one for the kind of file. */
	private static final Set<String> KNOWN_EXTENSIONS = Set.of("pdf", "jpg", "jpeg", "png");

	private static final String FALLBACK_NAME = "scan";

	/** Leaves room for the ending within the 255 characters a name may have. */
	private static final int MAX_NAME_LENGTH = 200;

	/** Characters that mean something to a file system and so cannot be in a file's name. */
	private static final String NOT_FOR_FILE_NAMES = "\"<>:|?*";

	private static final int ZERO_WIDTH_NON_JOINER = 0x200C;

	private static final int ZERO_WIDTH_JOINER = 0x200D;

	private final String mediaType;

	private final String extension;

	private final String label;

	private final int[] signature;

	ScanType(String mediaType, String extension, String label, int[] signature) {
		this.mediaType = mediaType;
		this.extension = extension;
		this.label = label;
		this.signature = signature;
	}

	/** The content type the file is stored and handed out with, such as {@code application/pdf}. */
	public String mediaType() {
		return this.mediaType;
	}

	/** The kind of file in words, for a history entry. */
	public static String labelOf(String mediaType) {
		for (ScanType type : values()) {
			if (type.mediaType.equals(mediaType)) {
				return type.label;
			}
		}
		throw new IllegalArgumentException("Not a kind of file that is accepted: " + mediaType);
	}

	/** @return the kind of file this content is, or empty if it is none of the accepted kinds */
	public static Optional<ScanType> detect(byte[] content) {
		for (ScanType type : values()) {
			if (type.matches(content)) {
				return Optional.of(type);
			}
		}
		return Optional.empty();
	}

	private boolean matches(byte[] content) {
		if (content.length < this.signature.length) {
			return false;
		}
		for (int i = 0; i < this.signature.length; i++) {
			if ((content[i] & 0xFF) != this.signature[i]) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The name a file of this kind is kept under, made from the name it was uploaded with.
	 *
	 * <p>The uploaded name comes from someone's computer and is not to be trusted: it may hold
	 * a whole path, invisible characters or a misleading ending. What comes out is a plain
	 * name, in whatever language it was written, that always ends the way this kind of file
	 * should.
	 */
	public String fileName(String uploadedAs) {
		String name = (uploadedAs != null) ? uploadedAs : "";
		name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
		StringBuilder plain = new StringBuilder();
		name.codePoints().forEach((character) -> {
			if (Character.isWhitespace(character) || Character.isSpaceChar(character)) {
				if (!plain.isEmpty() && plain.charAt(plain.length() - 1) != ' ') {
					plain.append(' ');
				}
			}
			else if (NOT_FOR_FILE_NAMES.indexOf(character) >= 0) {
				plain.append('_');
			}
			else if (isVisible(character)) {
				plain.appendCodePoint(character);
			}
		});
		// The ending is looked for before leading dots go, so that ".pdf" is an ending, not a name.
		String base = trimmed(plain.toString(), false);
		int dot = base.lastIndexOf('.');
		if (dot >= 0 && KNOWN_EXTENSIONS.contains(base.substring(dot + 1).toLowerCase(Locale.ROOT))) {
			base = base.substring(0, dot);
		}
		base = trimmed(base, true);
		if (base.codePointCount(0, base.length()) > MAX_NAME_LENGTH) {
			base = trimmed(base.substring(0, base.offsetByCodePoints(0, MAX_NAME_LENGTH)), true);
		}
		return (base.isEmpty() ? FALLBACK_NAME : base) + "." + this.extension;
	}

	/**
	 * Control characters and characters that only steer how text is displayed are left out.
	 * The second kind can make a name read as something it is not, for example by reversing
	 * the direction of its ending. The two joiners are kept: Sinhala and Tamil spelling needs
	 * them, and they cannot be used that way.
	 */
	private static boolean isVisible(int character) {
		if (character == ZERO_WIDTH_NON_JOINER || character == ZERO_WIDTH_JOINER) {
			return true;
		}
		return switch (Character.getType(character)) {
			case Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE,
					Character.UNASSIGNED ->
				false;
			default -> true;
		};
	}

	/** Without the dots and spaces a name must not end with nor, if asked, begin with. */
	private static String trimmed(String name, boolean startToo) {
		int start = 0;
		int end = name.length();
		while (startToo && start < end && isDotOrSpace(name.charAt(start))) {
			start++;
		}
		while (end > start && isDotOrSpace(name.charAt(end - 1))) {
			end--;
		}
		return name.substring(start, end);
	}

	private static boolean isDotOrSpace(char character) {
		return character == '.' || character == ' ';
	}

}
