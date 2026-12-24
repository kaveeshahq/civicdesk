package com.civicdesk.procurement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.asset.AssetCategory;
import com.civicdesk.asset.AssetIntake;
import com.civicdesk.asset.AssetRef;
import com.civicdesk.asset.PurchasedAsset;
import com.civicdesk.procurement.ProcurementService.RegisteredAsset;
import com.civicdesk.procurement.ProcurementService.RequestView;
import com.civicdesk.servicedesk.CaseProcurementEvent;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.InstitutionAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What happens to a procurement request once it is approved: it is ordered, what was ordered
 * arrives, and what is equipment is entered in the asset register.
 *
 * <p>All of this is for those who look after procurement; the controller lets nobody else in.
 * The asset register is not written to from here. It is asked to enter what arrived, and
 * decides for itself whether the member may.
 */
@Service
class ProcurementPurchaseService {

	/** As much as the asset register holds of a description. */
	private static final int ASSET_DESCRIPTION_LENGTH = 300;

	private final ProcurementService requests;

	private final ProcurementRequestRepository repository;

	private final ProcurementItemRepository items;

	private final ProcurementQuotationRepository quotations;

	private final ProcurementAssetRepository boughtAssets;

	private final ProcurementActivityRepository activities;

	private final AssetIntake register;

	private final MemberDirectory members;

	private final EntityManager entityManager;

	private final ProcurementNotices notices;

	ProcurementPurchaseService(ProcurementService requests, ProcurementRequestRepository repository,
			ProcurementItemRepository items, ProcurementQuotationRepository quotations,
			ProcurementAssetRepository boughtAssets, ProcurementActivityRepository activities, AssetIntake register,
			MemberDirectory members, ProcurementNotices notices, EntityManager entityManager) {
		this.notices = notices;
		this.requests = requests;
		this.repository = repository;
		this.items = items;
		this.quotations = quotations;
		this.boughtAssets = boughtAssets;
		this.activities = activities;
		this.register = register;
		this.members = members;
		this.entityManager = entityManager;
	}

	/**
	 * Notes that an approved request was ordered from the supplier it was approved on.
	 * @param reference the purchase order, as the institution numbers it
	 * @param expectedOn when the supplier is to deliver, if that is known
	 */
	@Transactional
	RequestView order(UUID id, String reference, LocalDate orderedOn, LocalDate expectedOn,
			InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadVisible(id, access);
		request.order(reference, orderedOn, expectedOn, this.requests.today());
		this.repository.saveAndFlush(request);
		String supplier = supplierOf(request);
		String due = (expectedOn != null) ? ", expected by " + expectedOn : "";
		this.activities.save(ProcurementActivity.statusChanged(request.getId(), access.membershipId(),
				ProcurementStatus.APPROVED, ProcurementStatus.ORDERED,
				"Order " + request.getOrderReference() + ", placed with " + supplier + " on " + orderedOn + due));
		this.requests.tellCase(request, CaseProcurementEvent.ORDERED, access,
				". Ordered from " + supplier + " (order " + request.getOrderReference() + ")" + due);
		return this.requests.describe(request, access);
	}

	/**
	 * Notes that what was ordered arrived, all of it.
	 * @param reference the delivery note, invoice or goods received note, if there is one
	 * @param note anything else worth saying about the delivery
	 */
	@Transactional
	RequestView receive(UUID id, LocalDate receivedOn, String reference, String note, InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadVisible(id, access);
		request.receive(receivedOn, reference, this.requests.today());
		this.repository.saveAndFlush(request);
		String withWhat = (request.getReceiptReference() != null) ? " with " + request.getReceiptReference() : "";
		String more = ProcurementRequest.tidy(note);
		this.activities.save(ProcurementActivity.statusChanged(request.getId(), access.membershipId(),
				ProcurementStatus.ORDERED, ProcurementStatus.RECEIVED,
				"Arrived on " + receivedOn + withWhat + ((more != null) ? ". " + more : "")));
		this.requests.tellCase(request, CaseProcurementEvent.RECEIVED, access, ". Arrived on " + receivedOn + withWhat);
		this.notices.arrived(request, access);
		return this.requests.describe(request, access);
	}

	/**
	 * Enters one piece of what arrived in the asset register, as bought under one line of the
	 * request. The register is told who it was bought from, when it arrived and under which
	 * order; what the piece is, and where it is kept, is said here.
	 *
	 * <p>Nothing is entered by itself: a licence or a repair is not an asset, and a serial
	 * number has to be read off the piece. A line gives as many assets as it asked for, and no
	 * more.
	 * @param lineNumber the line it was bought under
	 */
	@Transactional
	RegisteredAsset registerAsset(UUID id, int lineNumber, ArrivedAsset arrived, InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadVisible(id, access);
		request.requireOpen();
		if (request.getStatus() != ProcurementStatus.RECEIVED) {
			throw new ConflictException("procurement.not-received", request.getRequestNumber() + " is "
					+ request.getStatus().inWords() + ". Assets are entered once what was ordered has arrived.");
		}
		// Taken before counting, so two people entering the last piece of a line at the same
		// moment go one after the other. It also moves the request's version on: what came of
		// it is part of what it shows.
		this.entityManager.lock(request, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
		ProcurementItem line = this.items.findByRequestIdAndRemovedAtIsNullOrderByLineNumberAsc(request.getId())
			.stream()
			.filter((item) -> item.getLineNumber() == lineNumber)
			.findFirst()
			.orElseThrow(() -> new NotFoundException("procurement.item-not-found",
					request.getRequestNumber() + " has no line " + lineNumber + "."));
		if (this.boughtAssets.countByItemId(line.getId()) >= line.getQuantity()) {
			throw new ConflictException("procurement.line-fully-registered",
					"Line " + lineNumber + " of " + request.getRequestNumber() + " asked for " + line.getQuantity()
							+ ", and as many assets were already entered from it.");
		}
		AssetRef asset = this.register.registerPurchased(new PurchasedAsset(arrived.category(),
				(ProcurementRequest.tidy(arrived.description()) != null) ? arrived.description()
						: shortened(line.getDescription()),
				arrived.inventoryNumber(), arrived.serialNumber(), request.getReceivedOn(), supplierOf(request),
				(arrived.unitCost() != null) ? arrived.unitCost() : line.getEstimatedUnitPrice(),
				request.getOrderReference(), arrived.warrantyUntil(), arrived.notes(), arrived.locationId(),
				request.getRequestNumber() + " (order " + request.getOrderReference() + ")"), access);
		ProcurementAsset bought = this.boughtAssets
			.saveAndFlush(ProcurementAsset.of(line, asset.id(), access.membershipId()));
		this.requests.note(request, ProcurementActivityType.ASSET_REGISTERED, access,
				asset.assetNumber() + ": " + asset.description() + " (line " + lineNumber + ")");
		return RegisteredAsset.of(bought, lineNumber, asset, this.members.find(access.membershipId()).orElse(null));
	}

	/** A line may say more than the register has room for; what does not fit is cut off. */
	private static String shortened(String description) {
		return (description.length() > ASSET_DESCRIPTION_LENGTH)
				? description.substring(0, ASSET_DESCRIPTION_LENGTH - 1) + "…" : description;
	}

	/** Who the request was approved to be bought from. */
	private String supplierOf(ProcurementRequest request) {
		return this.quotations.findById(request.getApprovedQuotationId())
			.map(ProcurementQuotation::getSupplier)
			.orElse("(unknown supplier)");
	}

	/**
	 * A piece of equipment that arrived, as whoever unpacked it describes it.
	 *
	 * @param description the make and model, in words; left out, what the line asked for
	 * @param locationId where it is kept to begin with
	 * @param inventoryNumber the number in the institution's own inventory book, if it has one
	 * yet
	 * @param unitCost what this one piece cost, in rupees; left out, what the line thought one
	 * would cost
	 */
	record ArrivedAsset(AssetCategory category, String description, UUID locationId, String inventoryNumber,
			String serialNumber, LocalDate warrantyUntil, BigDecimal unitCost, String notes) {
	}

}
