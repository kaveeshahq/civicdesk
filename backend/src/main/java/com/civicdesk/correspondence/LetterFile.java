package com.civicdesk.correspondence;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.PayloadTooLargeException;
import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * The scanned copy of a letter, or one of several: what the file is, which letter it belongs
 * to and where it is kept. The file's content is not here; it is in the file storage.
 *
 * <p>A file attached by mistake is withdrawn, not deleted. Its record stays, marked with who
 * withdrew it, when and why, and from then on the file is not handed out.
 */
@Entity
@Table(name = "letter_file")
class LetterFile extends InstitutionScopedEntity {

	/** The largest file accepted: 10 MB. */
	static final long MAX_SIZE_BYTES = 10L * 1024 * 1024;

	/** How many files a letter can have at a time, not counting withdrawn ones. */
	static final int MAX_PER_LETTER = 20;

	@Column(name = "letter_id", updatable = false, nullable = false)
	private UUID letterId;

	@Column(name = "file_name", updatable = false, nullable = false, length = 255)
	private String fileName;

	@Column(name = "content_type", updatable = false, nullable = false, length = 50)
	private String contentType;

	@Column(name = "size_bytes", updatable = false, nullable = false)
	private long sizeBytes;

	@Column(name = "sha256", updatable = false, nullable = false, length = 64)
	private String sha256;

	@Column(name = "storage_key", updatable = false, nullable = false, length = 300)
	private String storageKey;

	@Column(name = "uploaded_by", updatable = false, nullable = false)
	private UUID uploadedBy;

	@Column(name = "withdrawn_by")
	private UUID withdrawnBy;

	@Column(name = "withdrawn_at")
	private Instant withdrawnAt;

	@Column(name = "withdrawn_reason", length = 500)
	private String withdrawnReason;

	protected LetterFile() {
	}

	/**
	 * Describes an uploaded file, after checking that it is one that can be accepted: not
	 * empty, not too big, and really a PDF, JPEG or PNG.
	 * @param uploadedAs the name the file had on the uploader's computer
	 * @param storageKey where the content will be kept
	 * @param uploadedBy the membership of whoever uploaded it
	 */
	static LetterFile of(UUID letterId, String uploadedAs, byte[] content, String storageKey, UUID uploadedBy) {
		if (content.length == 0) {
			throw new InvalidRequestException("file.empty", "The file is empty.");
		}
		requireAcceptableSize(content.length);
		LetterFileType type = LetterFileType.detect(content)
			.orElseThrow(() -> new InvalidRequestException("file.type-not-allowed",
					"Only PDF, JPEG and PNG files are accepted. This file is none of those, whatever its name says."));
		LetterFile file = new LetterFile();
		file.letterId = letterId;
		file.fileName = type.fileName(uploadedAs);
		file.contentType = type.mediaType();
		file.sizeBytes = content.length;
		file.sha256 = sha256(content);
		file.storageKey = storageKey;
		file.uploadedBy = uploadedBy;
		return file;
	}

	static void requireAcceptableSize(long sizeBytes) {
		if (sizeBytes > MAX_SIZE_BYTES) {
			throw new PayloadTooLargeException("file.too-large",
					"The file is too large. A file can be at most " + size(MAX_SIZE_BYTES) + ".");
		}
	}

	/**
	 * Marks the file as attached by mistake.
	 * @param withdrawnBy the membership of whoever withdrew it
	 */
	void withdraw(String reason, UUID withdrawnBy, Instant now) {
		requireNotWithdrawn();
		if (reason == null || reason.isBlank()) {
			throw new IllegalArgumentException("Withdrawing a file needs a reason.");
		}
		this.withdrawnReason = reason.strip();
		this.withdrawnBy = withdrawnBy;
		this.withdrawnAt = now;
	}

	void requireNotWithdrawn() {
		if (isWithdrawn()) {
			throw new ConflictException("letter.file-withdrawn",
					"This file was withdrawn. It can no longer be downloaded or changed.");
		}
	}

	boolean isWithdrawn() {
		return this.withdrawnAt != null;
	}

	/** The file in a few words, for the letter's history: {@code scan.pdf (PDF, 1.2 MB)}. */
	String described() {
		return this.fileName + " (" + LetterFileType.labelOf(this.contentType) + ", " + size(this.sizeBytes) + ")";
	}

	/** A size the way people say it: {@code 512 bytes}, {@code 340 KB}, {@code 1.2 MB}. */
	static String size(long bytes) {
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

	UUID getLetterId() {
		return this.letterId;
	}

	String getFileName() {
		return this.fileName;
	}

	String getContentType() {
		return this.contentType;
	}

	long getSizeBytes() {
		return this.sizeBytes;
	}

	String getSha256() {
		return this.sha256;
	}

	String getStorageKey() {
		return this.storageKey;
	}

	UUID getUploadedBy() {
		return this.uploadedBy;
	}

	UUID getWithdrawnBy() {
		return this.withdrawnBy;
	}

	Instant getWithdrawnAt() {
		return this.withdrawnAt;
	}

	String getWithdrawnReason() {
		return this.withdrawnReason;
	}

}
