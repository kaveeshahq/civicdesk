package com.civicdesk.transfer;

import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;

import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import com.civicdesk.transfer.TransferService.HistoryEntry;
import com.civicdesk.transfer.TransferService.TransferFilter;
import com.civicdesk.transfer.TransferService.TransferView;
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
 * The equipment transfers of the institution named in the URL.
 *
 * <p>By the time a method here runs, the security filter has already confirmed that the
 * caller is an active member of that institution and has made it the current one. The
 * annotations below then decide what this member may do: those who may see transfers may
 * look, and only those who look after them may ask for one, correct it or record what
 * happened to it.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/transfers")
@Tag(name = "Equipment transfers", description = "Equipment moving from one place to another")
class TransferController {

	private static final String VIEW = "hasAuthority('" + Authorities.INSTITUTION_TRANSFER_VIEW + "')";

	private static final String MANAGE = "hasAuthority('" + Authorities.INSTITUTION_TRANSFER_MANAGE + "')";

	private final TransferService transfers;

	TransferController(TransferService transfers) {
		this.transfers = transfers;
	}

	@PostMapping
	@PreAuthorize(MANAGE)
	@Operation(summary = "Ask for a piece of equipment to be moved. The transfer starts as REQUESTED and is given"
			+ " the next transfer number. Each end of the journey is either one of the institution's locations or"
			+ " an outside place in words. With caseId the transfer belongs to that case from the start, and the"
			+ " item may be left out to use the case's own description of its equipment.")
	public ResponseEntity<TransferView> request(@PathVariable UUID institutionId,
			@Valid @RequestBody RequestTransferRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		TransferView requested = this.transfers.request(request.details(), request.caseId(), access);
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/transfers/" + requested.id()))
			.body(requested);
	}

	@GetMapping
	@PreAuthorize(VIEW)
	@Operation(summary = "List transfers, most recently requested first. Can be narrowed by status, by a location at"
			+ " either end, by the case they belong to, or by text in the transfer number, the item, its serial or"
			+ " inventory number, or an outside place.")
	public PagedModel<TransferView> list(@RequestParam(required = false) TransferStatus status,
			@RequestParam(required = false) UUID locationId, @RequestParam(required = false) UUID caseId,
			@RequestParam(required = false) UUID assetId,
			@RequestParam(required = false) String q,
			@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
		return new PagedModel<>(
				this.transfers.search(new TransferFilter(status, locationId, caseId, assetId, q), pageable));
	}

	@GetMapping("/{id}")
	@PreAuthorize(VIEW)
	@Operation(summary = "Get one transfer, with where the item is now and who holds it.")
	public TransferView get(@PathVariable UUID id) {
		return this.transfers.get(id);
	}

	@PutMapping("/{id}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Correct a transfer. What changed is written to the transfer's history. Once the item has"
			+ " left, where it came from and where it is going can no longer be changed.")
	public TransferView changeDetails(@PathVariable UUID id, @Valid @RequestBody ChangeTransferRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.transfers.changeDetails(id, request.version(), request.details(), access);
	}

	@PutMapping("/{id}/dispatch")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Record that the item has left: when, who handed it over and who carries it. The first time,"
			+ " this marks the transfer as DISPATCHED, notes it on its case and moves that case to DISPATCHED if"
			+ " that is the case's next step. After that it corrects what was recorded.")
	public TransferView dispatch(@PathVariable UUID id, @Valid @RequestBody DispatchRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.transfers.dispatch(id, new TransferDispatch(request.dispatchedOn(), request.handedOverBy(),
				request.carriedBy(), request.note()), access);
	}

	@PutMapping("/{id}/receipt")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Record that the item has arrived: when, and who took it in. The first time, this marks the"
			+ " transfer as RECEIVED, notes it on its case and moves that case to RECEIVED if that is the case's"
			+ " next step; when a return arrives, the case moves to RETURNED instead. After that it corrects what"
			+ " was recorded. For a return, handedBackTo says who the item was given back to.")
	public TransferView receive(@PathVariable UUID id, @Valid @RequestBody ReceiptRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.transfers.receive(id,
				new TransferReceipt(request.receivedOn(), request.receivedBy(), request.handedBackTo(), request.note()),
				access);
	}

	@PostMapping("/{id}/return")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Ask for an item that has arrived to be sent back to where it came from. The return is a new"
			+ " transfer with its own number: the same item, the same route the other way, and the same case. An"
			+ " item is sent back once.")
	public ResponseEntity<TransferView> requestReturn(@PathVariable UUID institutionId, @PathVariable UUID id,
			@Valid @RequestBody ReturnRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		TransferView back = this.transfers.requestReturn(id, request.reason(), request.accessories(), access);
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/transfers/" + back.id()))
			.body(back);
	}

	@PostMapping("/{id}/cancel")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Call a transfer off before the item has left. It stays on record with the reason, and"
			+ " nothing more can be done to it.")
	public TransferView cancel(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.transfers.cancel(id, request.reason(), access);
	}

	@PostMapping("/{id}/withdraw")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Mark a transfer as entered by mistake, at any stage. It stays on record with the reason,"
			+ " and nothing more can be done to it.")
	public TransferView withdraw(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.transfers.withdraw(id, request.reason(), access);
	}

	@PutMapping("/{id}/case/{caseId}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Say which case a transfer belongs to. A transfer belongs to one case at most. The link is"
			+ " noted on the case's timeline.")
	public TransferView linkToCase(@PathVariable UUID id, @PathVariable UUID caseId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.transfers.linkToCase(id, caseId, access);
	}

	@DeleteMapping("/{id}/case")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Take a transfer off its case again. The removal is noted on the case's timeline.")
	public TransferView unlinkFromCase(@PathVariable UUID id,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.transfers.unlinkFromCase(id, access);
	}

	@GetMapping("/{id}/history")
	@PreAuthorize(VIEW)
	@Operation(summary = "Everything that has happened to a transfer, with who did it and when. Oldest first;"
			+ " sort=occurredAt,desc for newest first.")
	public PagedModel<HistoryEntry> history(@PathVariable UUID id,
			@PageableDefault(size = 50, sort = TransferService.HISTORY_SORT_FIELD,
					direction = Sort.Direction.ASC) Pageable pageable) {
		return new PagedModel<>(this.transfers.history(id, pageable));
	}

	/**
	 * One end of the journey. Give exactly one of the two.
	 *
	 * @param locationId one of the institution's locations
	 * @param place an outside place in words, such as a repair shop
	 */
	record PlaceRequest(UUID locationId, @Size(max = 200) String place) {

		TransferPlace toPlace() {
			return new TransferPlace(this.locationId, this.place);
		}

	}

	/**
	 * @param itemDescription the piece of equipment, in words; may be left out only when
	 * {@code caseId} names a case that describes its equipment
	 * @param itemIdentifier its serial or inventory number
	 * @param accessories what travels with it, such as cables or its box
	 * @param reason why it is being moved
	 * @param from where it is now
	 * @param to where it is to go
	 * @param caseId the case the transfer belongs to, if any
	 * @param assetId the asset in the register that is being moved; its description and number
	 * are then copied from the register, whatever was typed
	 */
	record RequestTransferRequest(@Size(max = 300) String itemDescription, @Size(max = 100) String itemIdentifier,
			@Size(max = 500) String accessories, @NotBlank @Size(max = 1000) String reason,
			@NotNull @Valid PlaceRequest from, @NotNull @Valid PlaceRequest to, UUID caseId, UUID assetId) {

		TransferDetails details() {
			return new TransferDetails(this.itemDescription, this.itemIdentifier, this.accessories, this.reason,
					this.from.toPlace(), this.to.toPlace(), this.assetId);
		}

	}

	/**
	 * @param assetId the asset in the register that is being moved, or nothing for an item that
	 * is only described in words
	 * @param version the version the client last read
	 */
	record ChangeTransferRequest(@NotBlank @Size(max = 300) String itemDescription,
			@Size(max = 100) String itemIdentifier, @Size(max = 500) String accessories,
			@NotBlank @Size(max = 1000) String reason, @NotNull @Valid PlaceRequest from,
			@NotNull @Valid PlaceRequest to, UUID assetId, @NotNull Long version) {

		TransferDetails details() {
			return new TransferDetails(this.itemDescription, this.itemIdentifier, this.accessories, this.reason,
					this.from.toPlace(), this.to.toPlace(), this.assetId);
		}

	}

	/**
	 * @param dispatchedOn the day the item left
	 * @param handedOverBy who gave it out, by name
	 * @param carriedBy who or what carries it, such as a driver, a vehicle or a courier
	 * @param note anything worth recording, such as the condition it left in
	 */
	record DispatchRequest(@NotNull LocalDate dispatchedOn, @NotBlank @Size(max = 200) String handedOverBy,
			@Size(max = 200) String carriedBy, @Size(max = 1000) String note) {
	}

	/**
	 * @param receivedOn the day the item arrived
	 * @param receivedBy who took it in, by name
	 * @param handedBackTo who the item was given back to, by name; only for a return, and it
	 * may be filled in later by sending the receipt again
	 * @param note anything worth recording, such as the condition it arrived in
	 */
	record ReceiptRequest(@NotNull LocalDate receivedOn, @NotBlank @Size(max = 200) String receivedBy,
			@Size(max = 200) String handedBackTo, @Size(max = 1000) String note) {
	}

	/**
	 * @param reason why the item is being sent back
	 * @param accessories what travels back with it; if left out, what came with it
	 */
	record ReturnRequest(@NotBlank @Size(max = 1000) String reason, @Size(max = 500) String accessories) {
	}

	/** @param reason why the transfer is being cancelled or withdrawn */
	record ReasonRequest(@NotBlank @Size(max = 500) String reason) {
	}

}
