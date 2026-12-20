package com.civicdesk.transfer;

import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.storage.Scan;
import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * A scan that belongs to a transfer, such as the signed handover note: what the file is, which
 * transfer it belongs to and where it is kept. The file's content is not here; it is in the
 * file storage.
 *
 * <p>A file attached by mistake is withdrawn, not deleted. Its record stays, marked with who
 * withdrew it, when and why, and from then on the file is not handed out.
 */
@Entity
@Table(name = "equipment_transfer_file")
class TransferFile extends InstitutionScopedEntity {

	/** How many files a transfer can have at a time, not counting withdrawn ones. */
	static final int MAX_PER_TRANSFER = 20;

	@Column(name = "transfer_id", updatable = false, nullable = false)
	private UUID transferId;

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

	protected TransferFile() {
	}

	/**
	 * Describes an uploaded file, after checking that it is one that can be accepted: not
	 * empty, not too big, and really a PDF, JPEG or PNG.
	 * @param uploadedAs the name the file had on the uploader's computer
	 * @param storageKey where the content will be kept
	 * @param uploadedBy the membership of whoever uploaded it
	 */
	static TransferFile of(UUID transferId, String uploadedAs, byte[] content, String storageKey, UUID uploadedBy) {
		Scan scan = Scan.inspect(uploadedAs, content);
		TransferFile file = new TransferFile();
		file.transferId = transferId;
		file.fileName = scan.fileName();
		file.contentType = scan.contentType();
		file.sizeBytes = scan.sizeBytes();
		file.sha256 = scan.sha256();
		file.storageKey = storageKey;
		file.uploadedBy = uploadedBy;
		return file;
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
			throw new ConflictException("transfer.file-withdrawn",
					"This file was withdrawn. It can no longer be downloaded or changed.");
		}
	}

	boolean isWithdrawn() {
		return this.withdrawnAt != null;
	}

	/** The file in a few words, for the transfer's history: {@code scan.pdf (PDF, 1.2 MB)}. */
	String described() {
		return Scan.describe(this.fileName, this.contentType, this.sizeBytes);
	}

	UUID getTransferId() {
		return this.transferId;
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
