package com.civicdesk.correspondence;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import com.civicdesk.correspondence.LetterFileService.FileContent;
import com.civicdesk.correspondence.LetterFileService.FileView;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import com.civicdesk.shared.storage.Scan;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * The scanned copies of the letters of the institution named in the URL.
 *
 * <p>Files are reached only through here, never straight from the file storage, so the same
 * rules decide who sees a file as decide who sees the register: those who may see the
 * register may look, and only those who keep it may attach a file or withdraw one. People who
 * see a letter only because it is linked to their case get no further than its basic facts.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/letters/{letterId}/files")
@Tag(name = "Letter files", description = "The scanned copies of letters in the register")
class LetterFileController {

	private static final String VIEW = "hasAuthority('" + Authorities.INSTITUTION_CORRESPONDENCE_VIEW + "')";

	private static final String MANAGE = "hasAuthority('" + Authorities.INSTITUTION_CORRESPONDENCE_MANAGE + "')";

	private final LetterFileService files;

	LetterFileController(LetterFileService files) {
		this.files = files;
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize(MANAGE)
	@Operation(summary = "Attach a scanned copy to a letter: one PDF, JPEG or PNG of up to 10 MB, sent as the form"
			+ " part 'file'. What the file is, is decided from its content, and its name is tidied to match.")
	public ResponseEntity<FileView> attach(@PathVariable UUID institutionId, @PathVariable UUID letterId,
			@RequestPart("file") MultipartFile file,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) throws IOException {
		Scan.requireAcceptableSize(file.getSize());
		FileView attached = this.files.attach(letterId, file.getOriginalFilename(), file.getBytes(), access);
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/letters/" + letterId + "/files/"
					+ attached.id() + "/content"))
			.body(attached);
	}

	@GetMapping
	@PreAuthorize(VIEW)
	@Operation(summary = "List a letter's files in the order they were attached. Withdrawn files are included and"
			+ " marked.")
	public List<FileView> list(@PathVariable UUID letterId) {
		return this.files.list(letterId);
	}

	@GetMapping("/{fileId}/content")
	@PreAuthorize(VIEW)
	@Operation(summary = "Download a file. It is always sent as a download, never shown in place. A withdrawn file"
			+ " cannot be downloaded.")
	public ResponseEntity<InputStreamResource> content(@PathVariable UUID letterId, @PathVariable UUID fileId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		FileContent file = this.files.open(letterId, fileId, access);
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(file.contentType()))
			.contentLength(file.sizeBytes())
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.attachment().filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
			.body(new InputStreamResource(file.content()));
	}

	@PostMapping("/{fileId}/withdraw")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Mark a file as attached by mistake. It stays listed with the reason, and can no longer be"
			+ " downloaded.")
	public FileView withdraw(@PathVariable UUID letterId, @PathVariable UUID fileId,
			@Valid @RequestBody WithdrawFileRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.files.withdraw(letterId, fileId, request.reason(), access);
	}

	record WithdrawFileRequest(@NotBlank @Size(max = 500) String reason) {
	}

}
