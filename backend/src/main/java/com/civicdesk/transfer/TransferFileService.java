package com.civicdesk.transfer;

import java.io.InputStream;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import com.civicdesk.shared.audit.AuditTrail;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.InstitutionAccess;
import com.civicdesk.shared.storage.DocumentStorage;
import com.civicdesk.transfer.TransferService.Person;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases for the scans that belong to the transfers of the current institution, such as
 * the signed handover note.
 *
 * <p>Who may call what is decided before these methods run, by the permissions on the
 * controller. A file is two things, its record in the database and its content in the file
 * storage, and the record is what counts: content with no record is never handed out. The
 * rules are the same as for the scanned copies of letters.
 */
@Service
class TransferFileService {

	private final EquipmentTransferRepository transfers;

	private final TransferFileRepository files;

	private final TransferHistory activities;

	private final MemberDirectory members;

	private final DocumentStorage storage;

	private final AuditTrail audit;

	TransferFileService(EquipmentTransferRepository transfers, TransferFileRepository files,
			TransferHistory activities, MemberDirectory members, DocumentStorage storage, AuditTrail audit) {
		this.transfers = transfers;
		this.files = files;
		this.activities = activities;
		this.members = members;
		this.storage = storage;
		this.audit = audit;
	}

	/**
	 * Attaches a scan to a transfer and notes it in the transfer's history.
	 * @param uploadedAs the name the file had on the uploader's computer
	 */
	@Transactional
	FileView attach(UUID transferId, String uploadedAs, byte[] content, InstitutionAccess access) {
		EquipmentTransfer transfer = loadTransfer(transferId);
		transfer.requireOpen();
		TransferFile file = TransferFile.of(transfer.getId(), uploadedAs, content, newStorageKey(transfer),
				access.membershipId());
		if (this.files.existsByTransferIdAndSha256AndWithdrawnAtIsNull(transfer.getId(), file.getSha256())) {
			throw alreadyAttached();
		}
		if (this.files.countByTransferIdAndWithdrawnAtIsNull(transfer.getId()) >= TransferFile.MAX_PER_TRANSFER) {
			throw new ConflictException("transfer.too-many-files", "A transfer can have at most "
					+ TransferFile.MAX_PER_TRANSFER + " files. Withdraw one that is not needed before adding another.");
		}
		try {
			this.files.saveAndFlush(file);
		}
		catch (DataIntegrityViolationException ex) {
			// Two uploads of the same scan at the same moment: the database let only one in.
			throw alreadyAttached();
		}
		this.activities.save(TransferActivity.of(transfer.getId(), TransferActivityType.FILE_ADDED,
				access.membershipId(), file.described()));
		// Last on purpose. If the storage fails, the record above is undone with it, so there
		// is never a record without its content.
		this.storage.store(file.getStorageKey(), content, file.getContentType());
		return describe(List.of(file)).get(0);
	}

	/** Every file the transfer ever had, withdrawn ones included, in the order they were attached. */
	@Transactional(readOnly = true)
	List<FileView> list(UUID transferId) {
		return describe(this.files.findByTransferIdOrderByCreatedAtAscIdAsc(loadTransfer(transferId).getId()));
	}

	/**
	 * Opens a file for reading. The caller must close the content.
	 *
	 * <p>Deliberately not one transaction: the database has answered and let go before the
	 * storage is asked, so no database connection is held while a file travels. Who took the
	 * file is written to the audit log first: if that cannot be written, nothing is handed over.
	 */
	FileContent open(UUID transferId, UUID fileId, InstitutionAccess access) {
		EquipmentTransfer transfer = this.transfers.findById(transferId)
			.orElseThrow(() -> transferNotFound(transferId));
		TransferFile file = this.files.findByIdAndTransferId(fileId, transferId)
			.orElseThrow(() -> fileNotFound(fileId));
		file.requireNotWithdrawn();
		this.audit.record(AuditEntry.of(AuditArea.TRANSFER, "FILE_DOWNLOADED", transfer.getId(),
				transfer.getTransferNumber(), file.getFileName(), access.membershipId()));
		return new FileContent(file.getFileName(), file.getContentType(), file.getSizeBytes(),
				this.storage.open(file.getStorageKey()));
	}

	/**
	 * Marks a file as attached by mistake. Its record stays with the reason, and its content
	 * is no longer handed out.
	 */
	@Transactional
	FileView withdraw(UUID transferId, UUID fileId, String reason, InstitutionAccess access) {
		EquipmentTransfer transfer = loadTransfer(transferId);
		transfer.requireOpen();
		TransferFile file = this.files.findByIdAndTransferId(fileId, transfer.getId())
			.orElseThrow(() -> fileNotFound(fileId));
		file.withdraw(reason, access.membershipId(), Instant.now().truncatedTo(ChronoUnit.MICROS));
		this.files.saveAndFlush(file);
		this.activities.save(TransferActivity.of(transfer.getId(), TransferActivityType.FILE_WITHDRAWN,
				access.membershipId(), file.getFileName() + ": " + file.getWithdrawnReason()));
		return describe(List.of(file)).get(0);
	}

	/**
	 * Where a new file is kept. The institution comes first, so each institution's files sit
	 * apart in the storage too, and the last part is random, so the place says nothing about
	 * the file and cannot be guessed.
	 */
	private static String newStorageKey(EquipmentTransfer transfer) {
		return "institutions/" + transfer.getInstitutionId() + "/transfers/" + transfer.getId() + "/"
				+ UUID.randomUUID();
	}

	private EquipmentTransfer loadTransfer(UUID id) {
		return this.transfers.findById(id).orElseThrow(() -> transferNotFound(id));
	}

	private static NotFoundException transferNotFound(UUID id) {
		return new NotFoundException("transfer.not-found", "No transfer has the id " + id + ".");
	}

	private static NotFoundException fileNotFound(UUID id) {
		return new NotFoundException("transfer.file-not-found",
				"This transfer has no file with the id " + id + ".");
	}

	private static ConflictException alreadyAttached() {
		return new ConflictException("transfer.file-already-attached",
				"This transfer already has exactly this file.");
	}

	private List<FileView> describe(List<TransferFile> found) {
		Map<UUID, MemberRef> people = this.members.findByIds(found.stream()
			.flatMap((file) -> Stream.of(file.getUploadedBy(), file.getWithdrawnBy()))
			.filter(Objects::nonNull)
			.distinct()
			.toList());
		return found.stream()
			.map((file) -> new FileView(file.getId(), file.getFileName(), file.getContentType(), file.getSizeBytes(),
					file.getSha256(), Person.of(people.get(file.getUploadedBy())), file.getCreatedAt(),
					file.isWithdrawn(), file.getWithdrawnReason(),
					(file.getWithdrawnBy() != null) ? Person.of(people.get(file.getWithdrawnBy())) : null,
					file.getWithdrawnAt()))
			.toList();
	}

	/**
	 * A file as shown to someone who may see transfers. Where it is kept is not part of it.
	 *
	 * @param contentType what the file is: {@code application/pdf}, {@code image/jpeg} or
	 * {@code image/png}
	 * @param sha256 the fingerprint of the content, to check a downloaded copy against
	 * @param withdrawn whether the file was marked as attached by mistake; if so it cannot be
	 * downloaded
	 */
	record FileView(UUID id, String fileName, String contentType, long sizeBytes, String sha256, Person uploadedBy,
			Instant uploadedAt, boolean withdrawn, String withdrawnReason, Person withdrawnBy, Instant withdrawnAt) {
	}

	/** A file's content, with what is needed to hand it to a browser. */
	record FileContent(String fileName, String contentType, long sizeBytes, InputStream content) {
	}

}
