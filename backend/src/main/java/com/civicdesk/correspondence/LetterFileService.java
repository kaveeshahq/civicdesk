package com.civicdesk.correspondence;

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
import com.civicdesk.correspondence.LetterService.Person;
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
 * Use cases for the scanned copies of the letters of the current institution.
 *
 * <p>Who may call what is decided before these methods run, by the permissions on the
 * controller. A file is two things, its record in the database and its content in the file
 * storage, and the record is what counts: content with no record is never handed out.
 */
@Service
class LetterFileService {

	private final LetterRepository letters;

	private final LetterFileRepository files;

	private final LetterHistory activities;

	private final MemberDirectory members;

	private final DocumentStorage storage;

	private final AuditTrail audit;

	LetterFileService(LetterRepository letters, LetterFileRepository files, LetterHistory activities,
			MemberDirectory members, DocumentStorage storage, AuditTrail audit) {
		this.letters = letters;
		this.files = files;
		this.activities = activities;
		this.members = members;
		this.storage = storage;
		this.audit = audit;
	}

	/**
	 * Attaches a scanned copy to a letter and notes it in the letter's history.
	 * @param uploadedAs the name the file had on the uploader's computer
	 */
	@Transactional
	FileView attach(UUID letterId, String uploadedAs, byte[] content, InstitutionAccess access) {
		Letter letter = loadLetter(letterId);
		letter.requireNotWithdrawn();
		LetterFile file = LetterFile.of(letter.getId(), uploadedAs, content, newStorageKey(letter),
				access.membershipId());
		if (this.files.existsByLetterIdAndSha256AndWithdrawnAtIsNull(letter.getId(), file.getSha256())) {
			throw alreadyAttached();
		}
		if (this.files.countByLetterIdAndWithdrawnAtIsNull(letter.getId()) >= LetterFile.MAX_PER_LETTER) {
			throw new ConflictException("letter.too-many-files", "A letter can have at most "
					+ LetterFile.MAX_PER_LETTER + " files. Withdraw one that is not needed before adding another.");
		}
		try {
			this.files.saveAndFlush(file);
		}
		catch (DataIntegrityViolationException ex) {
			// Two uploads of the same scan at the same moment: the database let only one in.
			throw alreadyAttached();
		}
		this.activities.save(LetterActivity.noted(letter.getId(), LetterActivityType.FILE_ADDED, access.membershipId(),
				file.described()));
		// Last on purpose. If the storage fails, the record above is undone with it, so there
		// is never a record without its content.
		this.storage.store(file.getStorageKey(), content, file.getContentType());
		return describe(List.of(file)).get(0);
	}

	/** Every file the letter ever had, withdrawn ones included, in the order they were attached. */
	@Transactional(readOnly = true)
	List<FileView> list(UUID letterId) {
		return describe(this.files.findByLetterIdOrderByCreatedAtAscIdAsc(loadLetter(letterId).getId()));
	}

	/**
	 * Opens a file for reading. The caller must close the content.
	 *
	 * <p>Deliberately not one transaction: the database has answered and let go before the
	 * storage is asked, so no database connection is held while a file travels. Who took the
	 * file is written to the audit log first: if that cannot be written, nothing is handed over.
	 */
	FileContent open(UUID letterId, UUID fileId, InstitutionAccess access) {
		Letter letter = this.letters.findById(letterId).orElseThrow(() -> letterNotFound(letterId));
		LetterFile file = this.files.findByIdAndLetterId(fileId, letterId).orElseThrow(() -> fileNotFound(fileId));
		file.requireNotWithdrawn();
		this.audit.record(AuditEntry.of(AuditArea.LETTER, "FILE_DOWNLOADED", letter.getId(), letter.getRegisterNumber(),
				file.getFileName(), access.membershipId()));
		return new FileContent(file.getFileName(), file.getContentType(), file.getSizeBytes(),
				this.storage.open(file.getStorageKey()));
	}

	/**
	 * Marks a file as attached by mistake. Its record stays with the reason, and its content
	 * is no longer handed out.
	 */
	@Transactional
	FileView withdraw(UUID letterId, UUID fileId, String reason, InstitutionAccess access) {
		Letter letter = loadLetter(letterId);
		letter.requireNotWithdrawn();
		LetterFile file = this.files.findByIdAndLetterId(fileId, letter.getId())
			.orElseThrow(() -> fileNotFound(fileId));
		file.withdraw(reason, access.membershipId(), Instant.now().truncatedTo(ChronoUnit.MICROS));
		this.files.saveAndFlush(file);
		this.activities.save(LetterActivity.noted(letter.getId(), LetterActivityType.FILE_WITHDRAWN,
				access.membershipId(), file.getFileName() + ": " + file.getWithdrawnReason()));
		return describe(List.of(file)).get(0);
	}

	/**
	 * Where a new file is kept. The institution comes first, so each institution's files sit
	 * apart in the storage too, and the last part is random, so the place says nothing about
	 * the file and cannot be guessed.
	 */
	private static String newStorageKey(Letter letter) {
		return "institutions/" + letter.getInstitutionId() + "/letters/" + letter.getId() + "/" + UUID.randomUUID();
	}

	private Letter loadLetter(UUID id) {
		return this.letters.findById(id).orElseThrow(() -> letterNotFound(id));
	}

	private static NotFoundException letterNotFound(UUID id) {
		return new NotFoundException("letter.not-found", "No letter has the id " + id + ".");
	}

	private static NotFoundException fileNotFound(UUID id) {
		return new NotFoundException("letter.file-not-found", "This letter has no file with the id " + id + ".");
	}

	private static ConflictException alreadyAttached() {
		return new ConflictException("letter.file-already-attached", "This letter already has exactly this file.");
	}

	private List<FileView> describe(List<LetterFile> found) {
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
	 * A file as shown to someone who may see the register. Where it is kept is not part of it.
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
