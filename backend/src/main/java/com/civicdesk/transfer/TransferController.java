package com.civicdesk.transfer;

import java.net.URI;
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
 * look, and only those who look after them may ask for one or correct it.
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
			+ " an outside place in words.")
	public ResponseEntity<TransferView> request(@PathVariable UUID institutionId,
			@Valid @RequestBody RequestTransferRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		TransferView requested = this.transfers.request(request.details(), access);
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/transfers/" + requested.id()))
			.body(requested);
	}

	@GetMapping
	@PreAuthorize(VIEW)
	@Operation(summary = "List transfers, most recently requested first. Can be narrowed by status, by a location at"
			+ " either end, or by text in the transfer number, the item, its serial or inventory number, or an"
			+ " outside place.")
	public PagedModel<TransferView> list(@RequestParam(required = false) TransferStatus status,
			@RequestParam(required = false) UUID locationId, @RequestParam(required = false) String q,
			@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
		return new PagedModel<>(this.transfers.search(new TransferFilter(status, locationId, q), pageable));
	}

	@GetMapping("/{id}")
	@PreAuthorize(VIEW)
	@Operation(summary = "Get one transfer.")
	public TransferView get(@PathVariable UUID id) {
		return this.transfers.get(id);
	}

	@PutMapping("/{id}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Correct a transfer. What changed is written to the transfer's history.")
	public TransferView changeDetails(@PathVariable UUID id, @Valid @RequestBody ChangeTransferRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.transfers.changeDetails(id, request.version(), request.details(), access);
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
	 * @param itemDescription the piece of equipment, in words
	 * @param itemIdentifier its serial or inventory number
	 * @param accessories what travels with it, such as cables or its box
	 * @param reason why it is being moved
	 * @param from where it is now
	 * @param to where it is to go
	 */
	record RequestTransferRequest(@NotBlank @Size(max = 300) String itemDescription,
			@Size(max = 100) String itemIdentifier, @Size(max = 500) String accessories,
			@NotBlank @Size(max = 1000) String reason, @NotNull @Valid PlaceRequest from,
			@NotNull @Valid PlaceRequest to) {

		TransferDetails details() {
			return new TransferDetails(this.itemDescription, this.itemIdentifier, this.accessories, this.reason,
					this.from.toPlace(), this.to.toPlace());
		}

	}

	/** @param version the version the client last read */
	record ChangeTransferRequest(@NotBlank @Size(max = 300) String itemDescription,
			@Size(max = 100) String itemIdentifier, @Size(max = 500) String accessories,
			@NotBlank @Size(max = 1000) String reason, @NotNull @Valid PlaceRequest from,
			@NotNull @Valid PlaceRequest to, @NotNull Long version) {

		TransferDetails details() {
			return new TransferDetails(this.itemDescription, this.itemIdentifier, this.accessories, this.reason,
					this.from.toPlace(), this.to.toPlace());
		}

	}

}
