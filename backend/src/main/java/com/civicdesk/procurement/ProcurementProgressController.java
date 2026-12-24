package com.civicdesk.procurement;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;

import com.civicdesk.asset.AssetCategory;
import com.civicdesk.procurement.ProcurementPurchaseService.ArrivedAsset;
import com.civicdesk.procurement.ProcurementService.RegisteredAsset;
import com.civicdesk.procurement.ProcurementService.RequestView;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What becomes of a procurement request after it is handed in: it is approved or rejected,
 * ordered and received, and what arrived is entered in the asset register.
 *
 * <p>Deciding is for those who may approve; which request each of them may decide is worked
 * out request by request. Ordering, receiving and entering assets is for those who look after
 * procurement.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/procurement-requests/{id}")
@Tag(name = "Procurement requests")
class ProcurementProgressController {

	/** Anyone who may decide some requests. */
	private static final String DECIDE = "hasAnyAuthority('" + Authorities.INSTITUTION_PROCUREMENT_APPROVE_DEPARTMENT
			+ "', '" + Authorities.INSTITUTION_PROCUREMENT_APPROVE + "')";

	private static final String MANAGE = "hasAuthority('" + Authorities.INSTITUTION_PROCUREMENT_MANAGE + "')";

	private final ProcurementApprovalService approvals;

	private final ProcurementPurchaseService purchases;

	ProcurementProgressController(ProcurementApprovalService approvals, ProcurementPurchaseService purchases) {
		this.approvals = approvals;
		this.purchases = purchases;
	}

	@PostMapping("/approve")
	@PreAuthorize(DECIDE)
	@Operation(summary = "Approve a request at the step it is waiting for. A SUBMITTED request gets its department's"
			+ " approval, from a manager of the department it is for. A DEPARTMENT_APPROVED request gets its final"
			+ " approval, on the quotation it recommends. Nobody approves a request they asked for themselves.")
	public RequestView approve(@PathVariable UUID id, @Valid @RequestBody ApproveRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.approvals.approve(id, request.note(), access);
	}

	@PostMapping("/reject")
	@PreAuthorize(DECIDE)
	@Operation(summary = "Reject a request at the step it is waiting for, with the reason. It ends there. To have it"
			+ " changed instead, send it back to DRAFT.")
	public RequestView reject(@PathVariable UUID id, @Valid @RequestBody RejectRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.approvals.reject(id, request.reason(), access);
	}

	@PostMapping("/order")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Note that an APPROVED request was ordered: the order's reference, the day it was placed"
			+ " and, if known, the day the delivery is due.")
	public RequestView order(@PathVariable UUID id, @Valid @RequestBody OrderRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.purchases.order(id, request.orderReference(), request.orderedOn(), request.expectedOn(), access);
	}

	@PostMapping("/receipt")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Note that what was ORDERED arrived, all of it: the day, and the delivery note, invoice or"
			+ " goods received note if there is one.")
	public RequestView receive(@PathVariable UUID id, @Valid @RequestBody ReceiptRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.purchases.receive(id, request.receivedOn(), request.reference(), request.note(), access);
	}

	@PostMapping("/assets")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Enter one piece of what a RECEIVED request brought in the asset register, as bought under"
			+ " one of its lines. The supplier, the day it arrived and the order are filled in from the request."
			+ " A line gives as many assets as it asked for, and no more.")
	public ResponseEntity<RegisteredAsset> registerAsset(@PathVariable UUID institutionId, @PathVariable UUID id,
			@Valid @RequestBody AssetRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		RegisteredAsset registered = this.purchases.registerAsset(id, request.lineNumber(), request.arrived(), access);
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/assets/" + registered.id()))
			.body(registered);
	}

	/** @param note anything the approver wants to say; may be left out */
	record ApproveRequest(@Size(max = 500) String note) {
	}

	/** @param reason why; whoever asked will read it */
	record RejectRequest(@NotBlank @Size(max = 500) String reason) {
	}

	/**
	 * @param orderReference the purchase order, as the institution numbers it
	 * @param expectedOn when the supplier is to deliver, if that is known
	 */
	record OrderRequest(@NotBlank @Size(max = 100) String orderReference, @NotNull LocalDate orderedOn,
			LocalDate expectedOn) {
	}

	/**
	 * @param reference the delivery note, invoice or goods received note, if there is one
	 * @param note anything else worth saying about the delivery
	 */
	record ReceiptRequest(@NotNull LocalDate receivedOn, @Size(max = 100) String reference,
			@Size(max = 500) String note) {
	}

	/**
	 * @param lineNumber the line of the request it was bought under
	 * @param description the make and model, in words; left out, what the line asked for
	 * @param locationId where it is kept to begin with
	 * @param unitCost what this one piece cost, in rupees; left out, what the line thought one
	 * would cost
	 */
	record AssetRequest(@NotNull @Min(1) Integer lineNumber, @NotNull AssetCategory category,
			@Size(max = 300) String description, @NotNull UUID locationId, @Size(max = 100) String inventoryNumber,
			@Size(max = 100) String serialNumber, LocalDate warrantyUntil,
			@DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal unitCost,
			@Size(max = 2000) String notes) {

		ArrivedAsset arrived() {
			return new ArrivedAsset(this.category, this.description, this.locationId, this.inventoryNumber,
					this.serialNumber, this.warrantyUntil, this.unitCost, this.notes);
		}

	}

}
