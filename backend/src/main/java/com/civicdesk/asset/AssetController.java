package com.civicdesk.asset;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.civicdesk.asset.AssetService.AssetFilter;
import com.civicdesk.asset.AssetService.AssetView;
import com.civicdesk.asset.AssetService.AssignmentView;
import com.civicdesk.asset.AssetService.HeldAsset;
import com.civicdesk.asset.AssetService.HistoryEntry;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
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
 * The asset register of the institution named in the URL.
 *
 * <p>By the time a method here runs, the security filter has already confirmed that the
 * caller is an active member of that institution and has made it the current one. The
 * annotations below then decide what this member may do: those who may see the register may
 * look, and only those who keep it may change it. Every member may see what they hold
 * themselves, and a Department Manager what their department has.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/assets")
@Tag(name = "Assets", description = "The register of the institution's IT equipment")
class AssetController {

	private static final String VIEW = "hasAuthority('" + Authorities.INSTITUTION_ASSET_VIEW + "')";

	private static final String MANAGE = "hasAuthority('" + Authorities.INSTITUTION_ASSET_MANAGE + "')";

	private static final String VIEW_OWN = "hasAuthority('" + Authorities.INSTITUTION_ASSET_VIEW_OWN + "')";

	private static final String VIEW_DEPARTMENT = "hasAuthority('" + Authorities.INSTITUTION_ASSET_VIEW_DEPARTMENT
			+ "')";

	private final AssetService assets;

	AssetController(AssetService assets) {
		this.assets = assets;
	}

	@PostMapping
	@PreAuthorize(MANAGE)
	@Operation(summary = "Enter a piece of equipment in the register. It is given the next asset number. The"
			+ " inventory number, if given, must not be carried by another asset. Status defaults to IN_STORE"
			+ " and condition to GOOD.")
	public ResponseEntity<AssetView> register(@PathVariable UUID institutionId,
			@Valid @RequestBody RegisterAssetRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		AssetView registered = this.assets.register(request.details(), request.status(), request.condition(),
				request.locationId(), access);
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/assets/" + registered.id()))
			.body(registered);
	}

	@GetMapping
	@PreAuthorize(VIEW)
	@Operation(summary = "List assets, most recently registered first. Can be narrowed by status, category,"
			+ " condition, the location they are kept at, whether they are under warranty, the member or the"
			+ " department that holds them, whether anybody holds them at all, or by text in the asset number, the"
			+ " description, the inventory or serial number, the supplier, the purchase reference or the name of"
			+ " a holder who is not a member. inRegister=true leaves out what was disposed of and the entries"
			+ " withdrawn as mistakes.")
	public PagedModel<AssetView> list(@RequestParam(required = false) AssetStatus status,
			@RequestParam(defaultValue = "false") boolean inRegister,
			@RequestParam(required = false) AssetCategory category,
			@RequestParam(required = false) AssetCondition condition, @RequestParam(required = false) UUID locationId,
			@RequestParam(required = false) WarrantyState warranty,
			@RequestParam(required = false) UUID holderMembershipId,
			@RequestParam(required = false) UUID departmentId, @RequestParam(required = false) Boolean assigned,
			@RequestParam(required = false) String q,
			@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
		return new PagedModel<>(this.assets.search(new AssetFilter(status, inRegister, category, condition, locationId,
				warranty, holderMembershipId, departmentId, assigned, q), pageable));
	}

	@GetMapping("/mine")
	@PreAuthorize(VIEW_OWN)
	@Operation(summary = "The equipment you hold now, by asset number: what each piece is, where it is kept and"
			+ " since when you have it. Open to every member; says nothing about what a piece cost.")
	public List<HeldAsset> mine(@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.assets.heldBy(access);
	}

	@GetMapping("/department")
	@PreAuthorize(VIEW_DEPARTMENT)
	@Operation(summary = "The equipment that was given out to your own department, most recently given first."
			+ " Empty if you are placed in no department.")
	public PagedModel<HeldAsset> department(
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access,
			@PageableDefault(size = 20) Pageable pageable) {
		return new PagedModel<>(this.assets.heldByDepartmentOf(access, pageable));
	}

	@GetMapping("/{id}")
	@PreAuthorize(VIEW)
	@Operation(summary = "Get one asset, with whether it is still under warranty today.")
	public AssetView get(@PathVariable UUID id) {
		return this.assets.get(id);
	}

	@PutMapping("/{id}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Correct what an asset's entry says about the piece of equipment and its purchase. What"
			+ " changed is written to the asset's history.")
	public AssetView changeDetails(@PathVariable UUID id, @Valid @RequestBody ChangeAssetRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.assets.changeDetails(id, request.version(), request.details(), access);
	}

	@PostMapping("/{id}/withdraw")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Mark an entry as made by mistake. It stays on record with the reason, gives up its"
			+ " inventory number, and nothing more can be done to it.")
	public AssetView withdraw(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.assets.withdraw(id, request.reason(), access);
	}

	@PutMapping("/{id}/assignment")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Give an asset to a person, a department or both. The person is a member, or a name in"
			+ " words for someone who has no account. Whoever held it before no longer does, from the same day."
			+ " An asset that was in store is in use from then on.")
	public AssetView assign(@PathVariable UUID id, @Valid @RequestBody AssignRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.assets.assign(id,
				new AssetHolder(request.holderMembershipId(), request.holderName(), request.departmentId()),
				request.assignedOn(), request.note(), access);
	}

	@PostMapping("/{id}/unassign")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Take an asset back from whoever holds it. One that was in use is in store from then"
			+ " on.")
	public AssetView unassign(@PathVariable UUID id, @Valid @RequestBody UnassignRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.assets.unassign(id, request.endedOn(), request.note(), access);
	}

	@GetMapping("/{id}/assignments")
	@PreAuthorize(VIEW)
	@Operation(summary = "Everyone who has held an asset, from when until when, the latest first.")
	public List<AssignmentView> assignments(@PathVariable UUID id) {
		return this.assets.assignments(id);
	}

	@PutMapping("/{id}/location")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Say where an asset is kept now.")
	public AssetView move(@PathVariable UUID id, @Valid @RequestBody MoveRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.assets.move(id, request.locationId(), request.note(), access);
	}

	@PutMapping("/{id}/status")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Say what an asset is being used for now: IN_USE, IN_STORE or UNDER_REPAIR. An asset"
			+ " that somebody holds cannot be in store; take it back first.")
	public AssetView changeStatus(@PathVariable UUID id, @Valid @RequestBody StatusRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.assets.changeStatus(id, request.status(), request.note(), access);
	}

	@PutMapping("/{id}/condition")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Say what state an asset was found in.")
	public AssetView changeCondition(@PathVariable UUID id, @Valid @RequestBody ConditionRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.assets.changeCondition(id, request.condition(), request.note(), access);
	}

	@PostMapping("/{id}/dispose")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Record that an asset has left the institution for good: condemned, sold, donated,"
			+ " transferred out or lost. Whoever held it no longer does. The entry stays on record, keeps its"
			+ " inventory number, and nothing more can be done to it.")
	public AssetView dispose(@PathVariable UUID id, @Valid @RequestBody DisposeRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.assets.dispose(id,
				new AssetDisposal(request.disposedOn(), request.method(), request.reason(), request.reference()),
				access);
	}

	@GetMapping("/{id}/history")
	@PreAuthorize(VIEW)
	@Operation(summary = "Everything that has happened to an asset's entry, with who did it and when. Oldest"
			+ " first; sort=occurredAt,desc for newest first.")
	public PagedModel<HistoryEntry> history(@PathVariable UUID id,
			@PageableDefault(size = 50, sort = AssetService.HISTORY_SORT_FIELD,
					direction = Sort.Direction.ASC) Pageable pageable) {
		return new PagedModel<>(this.assets.history(id, pageable));
	}

	/**
	 * @param description the make and model, in words
	 * @param inventoryNumber the number in the institution's own inventory book
	 * @param serialNumber the manufacturer's serial number
	 * @param status what it is being used for; IN_STORE if left out
	 * @param condition the state it is in; GOOD if left out
	 * @param locationId the location it is kept at
	 * @param purchasedOn the day it was bought
	 * @param supplier who it was bought from
	 * @param purchaseCost what it cost, in rupees
	 * @param purchaseReference the order, invoice or goods received note it was bought under
	 * @param warrantyUntil the last day of its warranty
	 * @param notes anything else worth knowing about it
	 */
	record RegisterAssetRequest(@NotNull AssetCategory category, @NotBlank @Size(max = 300) String description,
			@Size(max = 100) String inventoryNumber, @Size(max = 100) String serialNumber, AssetStatus status,
			AssetCondition condition, @NotNull UUID locationId, LocalDate purchasedOn,
			@Size(max = 200) String supplier,
			@DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal purchaseCost,
			@Size(max = 100) String purchaseReference, LocalDate warrantyUntil, @Size(max = 2000) String notes) {

		AssetDetails details() {
			return new AssetDetails(this.category, this.description, this.inventoryNumber, this.serialNumber,
					this.purchasedOn, this.supplier, this.purchaseCost, this.purchaseReference, this.warrantyUntil,
					this.notes);
		}

	}

	/**
	 * Everything the entry says about the piece of equipment, as it should read from now on. A
	 * detail that is left out is cleared.
	 *
	 * @param version the version the client last read
	 */
	record ChangeAssetRequest(@NotNull AssetCategory category, @NotBlank @Size(max = 300) String description,
			@Size(max = 100) String inventoryNumber, @Size(max = 100) String serialNumber, LocalDate purchasedOn,
			@Size(max = 200) String supplier,
			@DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal purchaseCost,
			@Size(max = 100) String purchaseReference, LocalDate warrantyUntil, @Size(max = 2000) String notes,
			@NotNull Long version) {

		AssetDetails details() {
			return new AssetDetails(this.category, this.description, this.inventoryNumber, this.serialNumber,
					this.purchasedOn, this.supplier, this.purchaseCost, this.purchaseReference, this.warrantyUntil,
					this.notes);
		}

	}

	/** @param reason why the entry was made by mistake */
	record ReasonRequest(@NotBlank @Size(max = 500) String reason) {
	}

	/**
	 * Who the asset is given to. At least one of the three must be said, and the person is named
	 * one way only.
	 *
	 * @param holderMembershipId the person, if they are a member
	 * @param holderName the person, in words, if they have no account
	 * @param departmentId the department that has the asset
	 * @param assignedOn the day it was given; today if left out
	 * @param note anything worth saying about it
	 */
	record AssignRequest(UUID holderMembershipId, @Size(max = 200) String holderName, UUID departmentId,
			LocalDate assignedOn, @Size(max = 500) String note) {
	}

	/**
	 * @param endedOn the day it was taken back; today if left out
	 * @param note anything worth saying about it
	 */
	record UnassignRequest(LocalDate endedOn, @Size(max = 500) String note) {
	}

	/** @param locationId the location the asset is kept at now */
	record MoveRequest(@NotNull UUID locationId, @Size(max = 500) String note) {
	}

	record StatusRequest(@NotNull AssetStatus status, @Size(max = 500) String note) {
	}

	record ConditionRequest(@NotNull AssetCondition condition, @Size(max = 500) String note) {
	}

	/**
	 * @param disposedOn the day the asset left the institution
	 * @param method how it left
	 * @param reason why, such as what the board of survey found
	 * @param reference the file, minute or letter the disposal was approved under
	 */
	record DisposeRequest(@NotNull LocalDate disposedOn, @NotNull DisposalMethod method,
			@NotBlank @Size(max = 500) String reason, @Size(max = 100) String reference) {
	}

}
