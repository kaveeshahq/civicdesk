package com.civicdesk.procurement;

import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.procurement.ProcurementService.Person;
import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import com.civicdesk.shared.audit.AuditTrail;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.InstitutionAccess;
import com.civicdesk.shared.storage.DocumentStorage;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases for the scanned copies of quotations.
 *
 * <p>A file is two things, its record in the database and its content in the file storage,
 * and the record is what counts: content with no record is never handed out. Whoever may see
 * the request may download; whoever may work on it may attach and withdraw. The rules are the
 * same as for the scanned copies of letters.
 */
@Service
class ProcurementFileService {

	private final ProcurementService requests;

	private final ProcurementQuotationService quotations;

	private final ProcurementQuotationFileRepository files;

	private final MemberDirectory members;

	private final DocumentStorage storage;

	private final AuditTrail audit;

	ProcurementFileService(ProcurementService requests, ProcurementQuotationService quotations,
			ProcurementQuotationFileRepository files, MemberDirectory members, DocumentStorage storage,
			AuditTrail audit) {
		this.requests = requests;
		this.quotations = quotations;
		this.files = files;
		this.members = members;
		this.storage = storage;
		this.audit = audit;
	}

	/**
	 * Attaches a scanned copy to a quotation and notes it in the request's timeline.
	 * @param uploadedAs the name the file had on the uploader's computer
	 */
	@Transactional
	FileView attach(UUID requestId, UUID quotationId, String uploadedAs, byte[] content, InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadToWorkOn(requestId, access);
		request.requireQuotationsOpen();
		ProcurementQuotation quotation = this.quotations.load(request, quotationId);
		quotation.requireNotWithdrawn();
		ProcurementQuotationFile file = ProcurementQuotationFile.of(quotation.getId(), uploadedAs, content,
				newStorageKey(request, quotation), access.membershipId());
		if (this.files.existsByQuotationIdAndSha256AndWithdrawnAtIsNull(quotation.getId(), file.getSha256())) {
			throw alreadyAttached();
		}
		if (this.files.countByQuotationIdAndWithdrawnAtIsNull(
				quotation.getId()) >= ProcurementQuotationFile.MAX_PER_QUOTATION) {
			throw new ConflictException("procurement.too-many-files",
					"A quotation can have at most " + ProcurementQuotationFile.MAX_PER_QUOTATION
							+ " files. Withdraw one that is not needed before adding another.");
		}
		try {
			this.files.saveAndFlush(file);
		}
		catch (DataIntegrityViolationException ex) {
			// Two uploads of the same scan at the same moment: the database let only one in.
			throw alreadyAttached();
		}
		this.requests.note(request, ProcurementActivityType.FILE_ADDED, access,
				quotation.getSupplier() + ": " + file.described());
		// Last on purpose. If the storage fails, the record above is undone with it, so there
		// is never a record without its content.
		this.storage.store(file.getStorageKey(), content, file.getContentType());
		return describe(List.of(file)).get(0);
	}

	/** Every file the quotation ever had, withdrawn ones included, in the order they were attached. */
	@Transactional(readOnly = true)
	List<FileView> list(UUID requestId, UUID quotationId, InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadVisible(requestId, access);
		ProcurementQuotation quotation = this.quotations.load(request, quotationId);
		return describe(this.files.findByQuotationIdOrderByCreatedAtAscIdAsc(quotation.getId()));
	}

	/**
	 * Opens a file for reading. The caller must close the content.
	 *
	 * <p>Deliberately not one transaction: the database has answered and let go before the
	 * storage is asked, so no database connection is held while a file travels. Who took the
	 * file is written to the audit log first: if that cannot be written, nothing is handed over.
	 */
	FileContent open(UUID requestId, UUID quotationId, UUID fileId, InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadVisible(requestId, access);
		ProcurementQuotation quotation = this.quotations.load(request, quotationId);
		ProcurementQuotationFile file = this.files.findByIdAndQuotationId(fileId, quotation.getId())
			.orElseThrow(() -> fileNotFound(fileId));
		file.requireNotWithdrawn();
		this.audit.record(AuditEntry.of(AuditArea.PROCUREMENT, "FILE_DOWNLOADED", request.getId(),
				request.getRequestNumber(), file.getFileName() + ", of the quotation from " + quotation.getSupplier(),
				access.membershipId()));
		return new FileContent(file.getFileName(), file.getContentType(), file.getSizeBytes(),
				this.storage.open(file.getStorageKey()));
	}

	/**
	 * Marks a file as attached by mistake. Its record stays with the reason, and its content
	 * is no longer handed out.
	 */
	@Transactional
	FileView withdraw(UUID requestId, UUID quotationId, UUID fileId, String reason, InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadToWorkOn(requestId, access);
		request.requireQuotationsOpen();
		ProcurementQuotation quotation = this.quotations.load(request, quotationId);
		ProcurementQuotationFile file = this.files.findByIdAndQuotationId(fileId, quotation.getId())
			.orElseThrow(() -> fileNotFound(fileId));
		file.withdraw(reason, access.membershipId(), ProcurementService.now());
		this.files.saveAndFlush(file);
		this.requests.note(request, ProcurementActivityType.FILE_WITHDRAWN, access,
				quotation.getSupplier() + ": " + file.getFileName() + ": " + file.getWithdrawnReason());
		return describe(List.of(file)).get(0);
	}

	/**
	 * Where a new file is kept. The institution comes first, so each institution's files sit
	 * apart in the storage too, and the last part is random, so the place says nothing about
	 * the file and cannot be guessed.
	 */
	private static String newStorageKey(ProcurementRequest request, ProcurementQuotation quotation) {
		return "institutions/" + request.getInstitutionId() + "/procurement/" + request.getId() + "/quotations/"
				+ quotation.getId() + "/" + UUID.randomUUID();
	}

	private static NotFoundException fileNotFound(UUID id) {
		return new NotFoundException("procurement.file-not-found",
				"This quotation has no file with the id " + id + ".");
	}

	private static ConflictException alreadyAttached() {
		return new ConflictException("procurement.file-already-attached",
				"This quotation already has exactly this file.");
	}

	private List<FileView> describe(List<ProcurementQuotationFile> found) {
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
	 * A file as shown to someone who may see the request. Where it is kept is not part of it.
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
