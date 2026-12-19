package com.civicdesk.correspondence;

import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;

import com.civicdesk.correspondence.LetterService.HistoryEntry;
import com.civicdesk.correspondence.LetterService.LetterFilter;
import com.civicdesk.correspondence.LetterService.LetterView;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.format.annotation.DateTimeFormat;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The correspondence register of the institution named in the URL.
 *
 * <p>By the time a method here runs, the security filter has already confirmed that the
 * caller is an active member of that institution and has made it the current one. The
 * annotations below then decide what this member may do: those who may see the register may
 * look, and only those who keep it may add to it or correct it.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/letters")
@Tag(name = "Letters", description = "The register of official letters received and sent")
class LetterController {

	private static final String VIEW = "hasAuthority('" + Authorities.INSTITUTION_CORRESPONDENCE_VIEW + "')";

	private static final String MANAGE = "hasAuthority('" + Authorities.INSTITUTION_CORRESPONDENCE_MANAGE + "')";

	private final LetterService letters;

	LetterController(LetterService letters) {
		this.letters = letters;
	}

	@PostMapping
	@PreAuthorize(MANAGE)
	@Operation(summary = "Enter a letter in the register. An incoming letter starts as RECEIVED, an outgoing one as"
			+ " PREPARED, and each is given the next register number of its kind.")
	public ResponseEntity<LetterView> record(@PathVariable UUID institutionId,
			@Valid @RequestBody RecordLetterRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		LetterView recorded = this.letters.record(request.direction(), request.details(), access);
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/letters/" + recorded.id()))
			.body(recorded);
	}

	@GetMapping
	@PreAuthorize(VIEW)
	@Operation(summary = "List the register, most recently entered first. Can be narrowed by direction, status and"
			+ " letter date, or by text in the subject, either number, or who the letter is from or to.")
	public PagedModel<LetterView> list(@RequestParam(required = false) LetterDirection direction,
			@RequestParam(required = false) LetterStatus status,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate datedFrom,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate datedTo,
			@RequestParam(required = false) String q,
			@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
		return new PagedModel<>(
				this.letters.search(new LetterFilter(direction, status, datedFrom, datedTo, q), pageable));
	}

	@GetMapping("/{id}")
	@PreAuthorize(VIEW)
	@Operation(summary = "Get one entry of the register.")
	public LetterView get(@PathVariable UUID id) {
		return this.letters.get(id);
	}

	@PutMapping("/{id}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Correct an entry. What changed is written to the entry's history. Whether the letter is"
			+ " incoming or outgoing cannot be changed.")
	public LetterView changeDetails(@PathVariable UUID id, @Valid @RequestBody ChangeLetterRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.letters.changeDetails(id, request.version(), request.details(), access);
	}

	@PutMapping("/{id}/dispatch")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Record how and when an outgoing letter left. The first time, this marks the letter as SENT"
			+ " and notes it on every case the letter is linked to. After that it corrects what was recorded.")
	public LetterView dispatch(@PathVariable UUID id, @Valid @RequestBody DispatchRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.letters.dispatch(id, request.sentOn(), request.deliveryMethod(), access);
	}

	@PostMapping("/{id}/withdraw")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Mark an entry as made by mistake. It stays in the register with the reason, and nothing"
			+ " more can be done to it.")
	public LetterView withdraw(@PathVariable UUID id, @Valid @RequestBody WithdrawRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.letters.withdraw(id, request.reason(), access);
	}

	@PutMapping("/{id}/cases/{caseId}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Link a letter to a case it concerns. A letter can be linked to several cases. The link is"
			+ " noted on the case's timeline.")
	public LetterView linkToCase(@PathVariable UUID id, @PathVariable UUID caseId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.letters.linkToCase(id, caseId, access);
	}

	@DeleteMapping("/{id}/cases/{caseId}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Take a letter's link to a case off again. The removal is noted on the case's timeline.")
	public LetterView unlinkFromCase(@PathVariable UUID id, @PathVariable UUID caseId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.letters.unlinkFromCase(id, caseId, access);
	}

	@GetMapping("/{id}/history")
	@PreAuthorize(VIEW)
	@Operation(summary = "Everything that has happened to an entry, with who did it and when. Oldest first;"
			+ " sort=occurredAt,desc for newest first.")
	public PagedModel<HistoryEntry> history(@PathVariable UUID id,
			@PageableDefault(size = 50, sort = LetterService.HISTORY_SORT_FIELD,
					direction = Sort.Direction.ASC) Pageable pageable) {
		return new PagedModel<>(this.letters.history(id, pageable));
	}

	/**
	 * @param referenceNumber the official reference written on the letter; required for an
	 * outgoing letter
	 * @param letterDate the date written on the letter
	 * @param correspondent who the letter is from (incoming) or to (outgoing)
	 * @param receivedOn the day it arrived; required for an incoming letter, not used otherwise
	 * @param deliveryMethod how it arrived; incoming letters only
	 */
	record RecordLetterRequest(@NotNull LetterDirection direction, @Size(max = 100) String referenceNumber,
			@NotBlank @Size(max = 300) String subject, @NotNull LocalDate letterDate,
			@NotBlank @Size(max = 200) String correspondent, LocalDate receivedOn, DeliveryMethod deliveryMethod,
			@Size(max = 2000) String summary) {

		LetterDetails details() {
			return new LetterDetails(this.referenceNumber, this.subject, this.letterDate, this.correspondent,
					this.receivedOn, this.deliveryMethod, this.summary);
		}

	}

	/**
	 * @param sentOn the day the letter left
	 * @param deliveryMethod how it left
	 */
	record DispatchRequest(@NotNull LocalDate sentOn, @NotNull DeliveryMethod deliveryMethod) {
	}

	record WithdrawRequest(@NotBlank @Size(max = 500) String reason) {
	}

	/** @param version the version the client last read */
	record ChangeLetterRequest(@Size(max = 100) String referenceNumber, @NotBlank @Size(max = 300) String subject,
			@NotNull LocalDate letterDate, @NotBlank @Size(max = 200) String correspondent, LocalDate receivedOn,
			DeliveryMethod deliveryMethod, @Size(max = 2000) String summary, @NotNull Long version) {

		LetterDetails details() {
			return new LetterDetails(this.referenceNumber, this.subject, this.letterDate, this.correspondent,
					this.receivedOn, this.deliveryMethod, this.summary);
		}

	}

}
