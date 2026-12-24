package com.civicdesk.procurement;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.civicdesk.procurement.ProcurementFileService.FileContent;
import com.civicdesk.procurement.ProcurementFileService.FileView;
import com.civicdesk.procurement.ProcurementQuotationService.QuotationView;
import com.civicdesk.shared.security.InstitutionAccess;
import com.civicdesk.shared.storage.Scan;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * The quotations of a procurement request, and their scanned copies.
 *
 * <p>Whoever may see the request may see its quotations and download their files; whoever may
 * work on the request may add, correct, withdraw and recommend. Files are reached only through
 * here, never straight from the file storage.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/procurement-requests/{requestId}/quotations")
@Tag(name = "Procurement quotations", description = "What suppliers offered for a procurement request")
class ProcurementQuotationController {

	private final ProcurementQuotationService quotations;

	private final ProcurementFileService files;

	ProcurementQuotationController(ProcurementQuotationService quotations, ProcurementFileService files) {
		this.quotations = quotations;
		this.files = files;
	}

	@PostMapping
	@PreAuthorize(ProcurementController.WRITE)
	@Operation(summary = "Add what a supplier offered: who, for how much, when, and until when the offer stands."
			+ " Possible while the request is a draft and after it is handed in.")
	public ResponseEntity<QuotationView> add(@PathVariable UUID institutionId, @PathVariable UUID requestId,
			@Valid @RequestBody QuotationRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		QuotationView added = this.quotations.add(requestId, request.details(), access);
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/procurement-requests/" + requestId
					+ "/quotations"))
			.body(added);
	}

	@GetMapping
	@PreAuthorize(ProcurementController.READ)
	@Operation(summary = "List a request's quotations in the order they were added. Withdrawn ones are included"
			+ " and marked. Each says whether it is the cheapest and whether it is the recommended one.")
	public List<QuotationView> list(@PathVariable UUID requestId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.quotations.list(requestId, access);
	}

	@PutMapping("/{quotationId}")
	@PreAuthorize(ProcurementController.WRITE)
	@Operation(summary = "Correct what a quotation says. What changed is written to the request's timeline.")
	public QuotationView change(@PathVariable UUID requestId, @PathVariable UUID quotationId,
			@Valid @RequestBody ChangeQuotationRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.quotations.change(requestId, quotationId, request.version(), request.details(), access);
	}

	@PostMapping("/{quotationId}/withdraw")
	@PreAuthorize(ProcurementController.WRITE)
	@Operation(summary = "Mark a quotation as added by mistake. It stays listed with the reason and no longer"
			+ " counts.")
	public QuotationView withdraw(@PathVariable UUID requestId, @PathVariable UUID quotationId,
			@Valid @RequestBody ReasonRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.quotations.withdraw(requestId, quotationId, request.reason(), access);
	}

	@PutMapping("/{quotationId}/recommendation")
	@PreAuthorize(ProcurementController.WRITE)
	@Operation(summary = "Mark a quotation as the one to go with, in place of whichever was. One that is not the"
			+ " cheapest needs a reason.")
	public QuotationView recommend(@PathVariable UUID requestId, @PathVariable UUID quotationId,
			@Valid @RequestBody RecommendRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.quotations.recommend(requestId, quotationId, request.reason(), access);
	}

	@DeleteMapping("/{quotationId}/recommendation")
	@PreAuthorize(ProcurementController.WRITE)
	@Operation(summary = "Take back the mark as the one to go with, so the request recommends no quotation.")
	public QuotationView stopRecommending(@PathVariable UUID requestId, @PathVariable UUID quotationId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.quotations.stopRecommending(requestId, quotationId, access);
	}

	// --- scanned copies ---------------------------------------------------------------------

	@PostMapping(path = "/{quotationId}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize(ProcurementController.WRITE)
	@Operation(summary = "Attach the scanned copy of a quotation: one PDF, JPEG or PNG of up to 10 MB, sent as the"
			+ " form part 'file'. What the file is, is decided from its content, and its name is tidied to match.")
	public ResponseEntity<FileView> attach(@PathVariable UUID institutionId, @PathVariable UUID requestId,
			@PathVariable UUID quotationId, @RequestPart("file") MultipartFile file,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) throws IOException {
		Scan.requireAcceptableSize(file.getSize());
		FileView attached = this.files.attach(requestId, quotationId, file.getOriginalFilename(), file.getBytes(),
				access);
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/procurement-requests/" + requestId
					+ "/quotations/" + quotationId + "/files/" + attached.id() + "/content"))
			.body(attached);
	}

	@GetMapping("/{quotationId}/files")
	@PreAuthorize(ProcurementController.READ)
	@Operation(summary = "List a quotation's files in the order they were attached. Withdrawn files are included"
			+ " and marked.")
	public List<FileView> files(@PathVariable UUID requestId, @PathVariable UUID quotationId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.files.list(requestId, quotationId, access);
	}

	@GetMapping("/{quotationId}/files/{fileId}/content")
	@PreAuthorize(ProcurementController.READ)
	@Operation(summary = "Download a file. It is always sent as a download, never shown in place. A withdrawn file"
			+ " cannot be downloaded.")
	public ResponseEntity<InputStreamResource> content(@PathVariable UUID requestId, @PathVariable UUID quotationId,
			@PathVariable UUID fileId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		FileContent file = this.files.open(requestId, quotationId, fileId, access);
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(file.contentType()))
			.contentLength(file.sizeBytes())
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.attachment().filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
			.body(new InputStreamResource(file.content()));
	}

	@PostMapping("/{quotationId}/files/{fileId}/withdraw")
	@PreAuthorize(ProcurementController.WRITE)
	@Operation(summary = "Mark a file as attached by mistake. It stays listed with the reason, and can no longer be"
			+ " downloaded.")
	public FileView withdrawFile(@PathVariable UUID requestId, @PathVariable UUID quotationId,
			@PathVariable UUID fileId, @Valid @RequestBody ReasonRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.files.withdraw(requestId, quotationId, fileId, request.reason(), access);
	}

	/**
	 * @param supplierReference the number the supplier put on it, if any
	 * @param quotedOn the day the supplier made the offer
	 * @param amount the whole offer, in rupees
	 * @param validUntil the last day the offer stands, if the supplier said
	 */
	record QuotationRequest(@NotBlank @Size(max = 200) String supplier, @Size(max = 100) String supplierReference,
			@NotNull LocalDate quotedOn,
			@NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 12, fraction = 2) BigDecimal amount,
			LocalDate validUntil, @Size(max = 1000) String note) {

		QuotationDetails details() {
			return new QuotationDetails(this.supplier, this.supplierReference, this.quotedOn, this.amount,
					this.validUntil, this.note);
		}

	}

	/**
	 * A correction replaces what the quotation says: a reference, day or note that is left out
	 * is taken off.
	 *
	 * @param version the version of the quotation the caller last read
	 */
	record ChangeQuotationRequest(@NotBlank @Size(max = 200) String supplier,
			@Size(max = 100) String supplierReference, @NotNull LocalDate quotedOn,
			@NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 12, fraction = 2) BigDecimal amount,
			LocalDate validUntil, @Size(max = 1000) String note, @NotNull Long version) {

		QuotationDetails details() {
			return new QuotationDetails(this.supplier, this.supplierReference, this.quotedOn, this.amount,
					this.validUntil, this.note);
		}

	}

	/** @param reason why this one is the one to go with; needed when it is not the cheapest */
	record RecommendRequest(@Size(max = 1000) String reason) {
	}

	/** @param reason why it was added or attached by mistake */
	record ReasonRequest(@NotBlank @Size(max = 500) String reason) {
	}

}
