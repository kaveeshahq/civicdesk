package com.civicdesk.transfer;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.asset.AssetDirectory;
import com.civicdesk.asset.AssetJourney;
import com.civicdesk.asset.AssetJourneys;
import com.civicdesk.asset.AssetRef;
import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.organization.UnitRef;
import com.civicdesk.servicedesk.CaseDirectory;
import com.civicdesk.servicedesk.CaseEquipment;
import com.civicdesk.servicedesk.CaseRef;
import com.civicdesk.servicedesk.CaseTimeline;
import com.civicdesk.servicedesk.CaseTransferEvent;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.InstitutionAccess;
import com.civicdesk.transfer.TransferFileRepository.FileCount;
import jakarta.persistence.criteria.Predicate;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Use cases for the equipment transfers of the current institution.
 *
 * <p>Who may call what is decided before these methods run, by the permissions on the
 * controller. Everything that changes a transfer also adds to its history, in the same
 * transaction, so the history can never disagree with the transfer. A transfer that belongs
 * to a case also tells the case, in that same transaction.
 */
@Service
class TransferService {

	static final Set<String> SORTABLE_FIELDS = Set.of("createdAt", "transferNumber");

	static final String HISTORY_SORT_FIELD = "occurredAt";

	private final EquipmentTransferRepository transfers;

	private final TransferActivityRepository activities;

	private final TransferFileRepository files;

	private final TransferNumbers numbers;

	private final MemberDirectory members;

	private final OrganizationDirectory organization;

	private final CaseDirectory cases;

	private final CaseTimeline caseTimeline;

	private final AssetDirectory assets;

	private final AssetJourneys assetJourneys;

	private final TransferNotices notices;

	private final ZoneId timeZone;

	/** @param timeZone decides what "today" is when a date is checked against it */
	TransferService(EquipmentTransferRepository transfers, TransferActivityRepository activities,
			TransferFileRepository files, TransferNumbers numbers, MemberDirectory members,
			OrganizationDirectory organization, CaseDirectory cases, CaseTimeline caseTimeline,
			AssetDirectory assets, AssetJourneys assetJourneys, TransferNotices notices,
			@Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.notices = notices;
		this.transfers = transfers;
		this.activities = activities;
		this.files = files;
		this.numbers = numbers;
		this.members = members;
		this.organization = organization;
		this.cases = cases;
		this.caseTimeline = caseTimeline;
		this.assets = assets;
		this.assetJourneys = assetJourneys;
		this.timeZone = ZoneId.of(timeZone);
	}

	/**
	 * Asks for a piece of equipment to be moved, and gives the transfer the next number.
	 * @param caseId the case the transfer belongs to, if any; must be one the caller may see.
	 * When the item is not described, the case's own description of its equipment is used.
	 */
	@Transactional
	TransferView request(TransferDetails details, UUID caseId, InstitutionAccess access) {
		CaseRef linked = (caseId != null) ? requireVisibleCase(caseId, access) : null;
		TransferDetails filed = withItem(details, caseId, access);
		requireUsable(filed.from());
		requireUsable(filed.to());
		EquipmentTransfer transfer = EquipmentTransfer.request(this.numbers.next(), filed, access.membershipId());
		if (linked != null) {
			transfer.linkToCase(caseId);
		}
		this.transfers.saveAndFlush(transfer);
		record(transfer, TransferActivityType.REQUESTED, access, null);
		if (linked != null) {
			noteLinked(transfer, linked, access);
		}
		return describe(transfer);
	}

	@Transactional(readOnly = true)
	TransferView get(UUID id) {
		return describe(load(id));
	}

	@Transactional(readOnly = true)
	Page<TransferView> search(TransferFilter filter, Pageable pageable) {
		for (Sort.Order order : pageable.getSort()) {
			if (!SORTABLE_FIELDS.contains(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. Sortable fields: " + String.join(", ", SORTABLE_FIELDS.stream().sorted().toList()) + ".");
			}
		}
		Page<EquipmentTransfer> page = this.transfers.findAll(matching(filter), pageable);
		List<TransferView> views = describe(page.getContent());
		return page.map((transfer) -> views.get(page.getContent().indexOf(transfer)));
	}

	/**
	 * Corrects a transfer, and writes what changed into its history. Sending the same details
	 * again changes nothing and records nothing.
	 * @param expectedVersion the version the caller last read
	 */
	@Transactional
	TransferView changeDetails(UUID id, long expectedVersion, TransferDetails details, InstitutionAccess access) {
		EquipmentTransfer transfer = load(id);
		if (transfer.getVersion() != expectedVersion) {
			throw new ConflictException("transfer.stale-version",
					"The transfer was changed after you loaded it. Reload it and apply your changes again.");
		}
		transfer.requireOpen();
		// A location that has gone out of use since may stay; only a newly chosen one is checked.
		// Once the item has left, the route cannot change at all, and the transfer says so itself.
		if (!transfer.getStatus().hasLeft()) {
			if (!details.from().equals(transfer.getFrom())) {
				requireUsable(details.from());
			}
			if (!details.to().equals(transfer.getTo())) {
				requireUsable(details.to());
			}
		}
		Map<UUID, UnitRef> locations = locationsOf(
				Stream.of(transfer.getFrom(), transfer.getTo(), details.from(), details.to()));
		TransferDetails corrected = aboutItsAsset(details, transfer, access);
		List<String> changes = transfer.changeDetails(corrected, (place) -> nameOf(place, locations),
				this::assetNumber);
		if (!changes.isEmpty()) {
			this.transfers.saveAndFlush(transfer);
			record(transfer, TransferActivityType.DETAILS_CHANGED, access, String.join("; ", changes));
		}
		return describe(transfer);
	}

	/**
	 * Asks for an item that has arrived to be sent back to where it came from. The return is a
	 * transfer of its own, with the next number, going the other way and belonging to the same
	 * case. An item is sent back once: while a return is under way, another cannot be asked for.
	 * @param accessories what travels back with the item; if not said, what came with it
	 */
	@Transactional
	TransferView requestReturn(UUID id, String reason, String accessories, InstitutionAccess access) {
		EquipmentTransfer original = load(id);
		openReturnOf(original).ifPresent((existing) -> {
			throw returnExists(existing);
		});
		EquipmentTransfer back = EquipmentTransfer.returning(original, this.numbers.next(), reason, accessories,
				access.membershipId());
		// The item has to go somewhere that is still in use. Where it is now is a fact.
		requireUsable(back.getTo());
		try {
			this.transfers.saveAndFlush(back);
		}
		catch (DataIntegrityViolationException ex) {
			// Two returns asked for at the same moment: the database let only one in.
			throw new ConflictException("transfer.return-exists", "This item is already being sent back.");
		}
		record(back, TransferActivityType.REQUESTED, access, "Return of " + original.getTransferNumber());
		record(original, TransferActivityType.RETURN_REQUESTED, access, back.getTransferNumber());
		if (back.getCaseId() != null) {
			noteLinked(back, this.cases.findByIds(List.of(back.getCaseId())).get(back.getCaseId()), access);
		}
		return describe(back);
	}

	/**
	 * Records that the item has left: when, who handed it over and who carries it. The first
	 * time, this is what marks the transfer as dispatched, and its case is told. After that it
	 * corrects what was recorded, and the case is told of the correction.
	 */
	@Transactional
	TransferView dispatch(UUID id, TransferDispatch dispatch, InstitutionAccess access) {
		EquipmentTransfer transfer = load(id);
		if (transfer.isReturn() && dispatch.dispatchedOn() != null) {
			EquipmentTransfer original = load(transfer.getReturnOf());
			requireSentBackAfterArrival(original.getReceipt().receivedOn(), dispatch.dispatchedOn());
		}
		if (transfer.getStatus().hasLeft()) {
			List<String> changes = transfer.correctDispatch(dispatch, today());
			noteCorrection(transfer, "Dispatch corrected. ", changes, access);
			return describe(transfer);
		}
		transfer.dispatch(dispatch, today());
		this.transfers.saveAndFlush(transfer);
		String who = ", handed over by " + dispatch.handedOverBy()
				+ ((dispatch.carriedBy() != null) ? ", carried by " + dispatch.carriedBy() : "");
		record(transfer, TransferActivityType.DISPATCHED, access, "Dispatched on " + dispatch.dispatchedOn() + who);
		if (transfer.getAssetId() != null) {
			this.assetJourneys.dispatched(transfer.getAssetId(), journeyOf(transfer), access);
		}
		String left = (transfer.isReturn() ? "Sent back on " : "Dispatched on ") + dispatch.dispatchedOn() + " "
				+ route(transfer) + who + ".";
		// On its way back the case does not move yet: it waits until the item has arrived.
		tellCase(transfer,
				transfer.isReturn() ? CaseTransferEvent.RETURN_DISPATCHED : CaseTransferEvent.DISPATCHED, access,
				left);
		this.notices.dispatched(transfer, left, access);
		return describe(transfer);
	}

	/**
	 * Records that the item has arrived: when, and who took it in. The first time, this is what
	 * marks the transfer as received, and its case is told. After that it corrects what was
	 * recorded, and the case is told of the correction. For an item that has come back, it can
	 * also say who the item was handed back to, then or later.
	 */
	@Transactional
	TransferView receive(UUID id, TransferReceipt receipt, InstitutionAccess access) {
		EquipmentTransfer transfer = load(id);
		if (transfer.getStatus() == TransferStatus.RECEIVED) {
			if (receipt.receivedOn() != null) {
				openReturnOf(transfer).map(EquipmentTransfer::getDispatch)
					.ifPresent((sentBack) -> requireSentBackAfterArrival(receipt.receivedOn(),
							sentBack.dispatchedOn()));
			}
			List<String> changes = transfer.correctReceipt(receipt, today());
			noteCorrection(transfer, "Receipt corrected. ", changes, access);
			return describe(transfer);
		}
		transfer.receive(receipt, today());
		this.transfers.saveAndFlush(transfer);
		String who = " by " + receipt.receivedBy()
				+ ((receipt.handedBackTo() != null) ? ", handed back to " + receipt.handedBackTo() : "");
		record(transfer, TransferActivityType.RECEIVED, access, "Received on " + receipt.receivedOn() + who);
		if (transfer.getAssetId() != null) {
			this.assetJourneys.received(transfer.getAssetId(), journeyOf(transfer), access);
		}
		String where = " at " + nameOf(transfer.getTo(), locationsOf(Stream.of(transfer.getTo())));
		String arrived = transfer.isReturn()
				? "Arrived back on " + receipt.receivedOn() + where + ", received" + who + "."
				: "Received on " + receipt.receivedOn() + where + who + ".";
		tellCase(transfer, transfer.isReturn() ? CaseTransferEvent.RETURNED : CaseTransferEvent.RECEIVED, access,
				arrived);
		this.notices.received(transfer, arrived, access);
		return describe(transfer);
	}

	/** Calls a transfer off before the item has left. It stays on record with the reason. */
	@Transactional
	TransferView cancel(UUID id, String reason, InstitutionAccess access) {
		EquipmentTransfer transfer = load(id);
		transfer.cancel(reason);
		this.transfers.saveAndFlush(transfer);
		record(transfer, TransferActivityType.CANCELLED, access, transfer.getClosedReason());
		tellCase(transfer, CaseTransferEvent.CANCELLED, access,
				"Cancelled before the item left: " + transfer.getClosedReason());
		return describe(transfer);
	}

	/**
	 * Marks a transfer as entered by mistake. It stays on record with the reason. A transfer
	 * whose item is being sent back cannot be withdrawn while that return stands: the return
	 * would be left without the journey it undoes.
	 */
	@Transactional
	TransferView withdraw(UUID id, String reason, InstitutionAccess access) {
		EquipmentTransfer transfer = load(id);
		openReturnOf(transfer).ifPresent((back) -> {
			throw new ConflictException("transfer.has-return", "This item is being sent back with "
					+ back.getTransferNumber() + ". Withdraw that return first if both were entered by mistake.");
		});
		transfer.withdraw(reason);
		this.transfers.saveAndFlush(transfer);
		record(transfer, TransferActivityType.WITHDRAWN, access, transfer.getClosedReason());
		if (transfer.getAssetId() != null && transfer.getDispatch() != null) {
			// The asset was told it had left. It is told that this was a mistake.
			this.assetJourneys.withdrawn(transfer.getAssetId(), transfer.getTransferNumber(), access);
		}
		tellCase(transfer, CaseTransferEvent.WITHDRAWN, access,
				"Entered by mistake: " + transfer.getClosedReason());
		return describe(transfer);
	}

	/**
	 * Says which case a transfer belongs to. The case must be one the caller may see. Linking
	 * to the case it already belongs to changes nothing. The case is told, but its stage is
	 * left alone: only recording a dispatch or a receipt moves a case.
	 */
	@Transactional
	TransferView linkToCase(UUID id, UUID caseId, InstitutionAccess access) {
		EquipmentTransfer transfer = load(id);
		transfer.requireOpen();
		CaseRef linked = requireVisibleCase(caseId, access);
		if (transfer.linkToCase(caseId)) {
			this.transfers.saveAndFlush(transfer);
			noteLinked(transfer, linked, access);
		}
		return describe(transfer);
	}

	/** Takes a transfer off its case again. Both keep a note of it. */
	@Transactional
	TransferView unlinkFromCase(UUID id, InstitutionAccess access) {
		EquipmentTransfer transfer = load(id);
		UUID caseId = transfer.unlinkFromCase();
		this.transfers.saveAndFlush(transfer);
		CaseRef unlinked = this.cases.findByIds(List.of(caseId)).get(caseId);
		record(transfer, TransferActivityType.CASE_UNLINKED, access, unlinked.caseNumber() + ": " + unlinked.title());
		this.caseTimeline.recordTransfer(caseId, CaseTransferEvent.UNLINKED, access, transfer.described() + ".");
		return describe(transfer);
	}

	/**
	 * The transfers that belong to a case, for anyone who may see the case: the basic facts of
	 * each and where the item is, in the order they were asked for. The full record of a
	 * transfer stays with those who look after transfers.
	 */
	@Transactional(readOnly = true)
	List<CaseTransfer> transfersOfCase(UUID caseId, InstitutionAccess access) {
		requireVisibleCase(caseId, access);
		List<EquipmentTransfer> found = this.transfers.findByCaseIdOrderByCreatedAtAscIdAsc(caseId);
		Map<UUID, UnitRef> locations = locationsOf(
				found.stream().flatMap((transfer) -> Stream.of(transfer.getFrom(), transfer.getTo())));
		Map<UUID, AssetRef> named = this.assets.findByIds(
				found.stream().map(EquipmentTransfer::getAssetId).filter(Objects::nonNull).distinct().toList());
		Map<UUID, EquipmentTransfer> returns = openReturnsOf(found);
		Map<UUID, EquipmentTransfer> originals = originalsOf(found);
		return found.stream()
			.map((transfer) -> new CaseTransfer(transfer.getId(), transfer.getTransferNumber(), transfer.getStatus(),
					transfer.getItemDescription(), transfer.getItemIdentifier(), AssetLink.of(named, transfer),
					PlaceView.of(transfer.getFrom(), locations), PlaceView.of(transfer.getTo(), locations),
					(transfer.getDispatch() != null) ? transfer.getDispatch().dispatchedOn() : null,
					(transfer.getReceipt() != null) ? transfer.getReceipt().receivedOn() : null,
					TransferRef.of(transfer.isReturn() ? originals.get(transfer.getReturnOf()) : null),
					Whereabouts.of(transfer, returns.get(transfer.getId()), locations)))
			.toList();
	}

	/** Everything that has happened to a transfer, oldest first unless asked otherwise. */
	@Transactional(readOnly = true)
	Page<HistoryEntry> history(UUID id, Pageable pageable) {
		EquipmentTransfer transfer = load(id);
		Sort.Direction direction = Sort.Direction.ASC;
		for (Sort.Order order : pageable.getSort()) {
			if (!HISTORY_SORT_FIELD.equals(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. A history is sorted by " + HISTORY_SORT_FIELD + " only.");
			}
			direction = order.getDirection();
		}
		// Entries written at the same instant keep the order they were written in.
		Page<TransferActivity> page = this.activities.findByTransferId(transfer.getId(), PageRequest
			.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(direction, HISTORY_SORT_FIELD, "id")));
		Map<UUID, MemberRef> people = this.members
			.findByIds(page.getContent().stream().map(TransferActivity::getActor).distinct().toList());
		return page.map((activity) -> new HistoryEntry(activity.getId(), activity.getType(),
				Person.of(people.get(activity.getActor())), activity.getOccurredAt(), activity.getNote()));
	}

	/**
	 * Fills in the item from the case the transfer belongs to, when the caller left it out. An
	 * item the caller did describe is taken as written.
	 */
	private TransferDetails withItem(TransferDetails details, UUID caseId, InstitutionAccess access) {
		if (details.assetId() != null) {
			return aboutItsAsset(details, null, access);
		}
		if (details.itemDescription() != null) {
			return details;
		}
		if (caseId == null) {
			throw itemRequired();
		}
		CaseEquipment equipment = this.cases.findEquipment(caseId).orElseThrow(TransferService::itemRequired);
		if (equipment.assetId() != null) {
			// The case names an asset, so its transfer moves that asset, unless the asset has
			// since left the register's care; then the case's own words are all there is.
			AssetRef asset = this.assets.findByIds(List.of(equipment.assetId())).get(equipment.assetId());
			if (asset != null && asset.open()) {
				return details.about(asset.description(), asset.identifier(), asset.id());
			}
		}
		return details.about(equipment.description(),
				(details.itemIdentifier() != null) ? details.itemIdentifier() : equipment.identifier(), null);
	}

	/**
	 * What a transfer says about its item when it names an asset: the register's own
	 * description and number, copied as they stand now, whatever was typed. The copy is not
	 * kept up to date afterwards.
	 *
	 * <p>The asset must be one the caller may name and that is still in the register's care.
	 * An asset the transfer already names is left as it is. Whether the asset may still be
	 * changed at this point is for the transfer itself to say.
	 * @param current the transfer being corrected, or {@code null} for a new one
	 */
	private TransferDetails aboutItsAsset(TransferDetails details, EquipmentTransfer current,
			InstitutionAccess access) {
		if (details.assetId() == null) {
			return details;
		}
		if (current != null && details.assetId().equals(current.getAssetId())) {
			return details.about(current.getItemDescription(), current.getItemIdentifier(), current.getAssetId());
		}
		if (current != null && (current.isReturn() || current.getStatus().hasLeft())) {
			return details;
		}
		AssetRef asset = this.assets.requireUsable(details.assetId(), access);
		return details.about(asset.description(), asset.identifier(), asset.id());
	}

	private String assetNumber(UUID assetId) {
		AssetRef asset = this.assets.findByIds(List.of(assetId)).get(assetId);
		return (asset != null) ? asset.assetNumber() : "(unknown asset)";
	}

	/** The journey as the asset register is told of it. */
	private AssetJourney journeyOf(EquipmentTransfer transfer) {
		Map<UUID, UnitRef> locations = locationsOf(Stream.of(transfer.getFrom(), transfer.getTo()));
		return new AssetJourney(transfer.getTransferNumber(), nameOf(transfer.getFrom(), locations),
				transfer.getTo().locationId(), nameOf(transfer.getTo(), locations));
	}

	private static InvalidRequestException itemRequired() {
		return new InvalidRequestException("transfer.item-required",
				"Say which item is being moved. It can only be left out for a transfer that belongs to a case"
						+ " which describes its equipment.");
	}

	private CaseRef requireVisibleCase(UUID caseId, InstitutionAccess access) {
		return this.cases.findVisibleTo(caseId, access)
			.orElseThrow(() -> new NotFoundException("case.not-found", "No case has the id " + caseId + "."));
	}

	private void record(EquipmentTransfer transfer, TransferActivityType type, InstitutionAccess access,
			String note) {
		this.activities.save(TransferActivity.of(transfer.getId(), type, access.membershipId(), note));
	}

	private void noteLinked(EquipmentTransfer transfer, CaseRef linked, InstitutionAccess access) {
		record(transfer, TransferActivityType.CASE_LINKED, access, linked.caseNumber() + ": " + linked.title());
		Map<UUID, UnitRef> locations = locationsOf(Stream.of(transfer.getFrom(), transfer.getTo()));
		String returnOf = transfer.isReturn()
				? "Return of " + load(transfer.getReturnOf()).getTransferNumber() + ". " : "";
		tellCase(transfer, CaseTransferEvent.LINKED, access,
				returnOf + Whereabouts.of(transfer, openReturnOf(transfer).orElse(null), locations).summary());
	}

	/** The transfer that is taking this transfer's item back, if one was asked for and still stands. */
	private Optional<EquipmentTransfer> openReturnOf(EquipmentTransfer transfer) {
		return this.transfers.findByReturnOfAndStatusNotIn(transfer.getId(), TransferStatus.CLOSED);
	}

	/** The same for several transfers at once, by the id of the transfer whose item goes back. */
	private Map<UUID, EquipmentTransfer> openReturnsOf(List<EquipmentTransfer> found) {
		if (found.isEmpty()) {
			return Map.of();
		}
		return this.transfers
			.findByReturnOfInAndStatusNotIn(found.stream().map(EquipmentTransfer::getId).toList(),
					TransferStatus.CLOSED)
			.stream()
			.collect(Collectors.toMap(EquipmentTransfer::getReturnOf, Function.identity()));
	}

	/** For the returns among these transfers, the transfers they are the way back of, by id. */
	private Map<UUID, EquipmentTransfer> originalsOf(List<EquipmentTransfer> found) {
		List<UUID> ids = found.stream().map(EquipmentTransfer::getReturnOf).filter(Objects::nonNull).distinct().toList();
		if (ids.isEmpty()) {
			return Map.of();
		}
		return this.transfers.findAllById(ids)
			.stream()
			.collect(Collectors.toMap(EquipmentTransfer::getId, Function.identity()));
	}

	private static ConflictException returnExists(EquipmentTransfer existing) {
		return new ConflictException("transfer.return-exists",
				"This item is already being sent back with " + existing.getTransferNumber() + ".");
	}

	/** An item cannot set off on its way back before the day it arrived. */
	private static void requireSentBackAfterArrival(LocalDate arrived, LocalDate sentBack) {
		if (sentBack.isBefore(arrived)) {
			throw new ConflictException("transfer.return-before-arrival", "The item arrived on " + arrived
					+ " and is said to have been sent back on " + sentBack
					+ ". It cannot be sent back before it arrived; correct whichever is wrong.");
		}
	}

	private void noteCorrection(EquipmentTransfer transfer, String what, List<String> changes,
			InstitutionAccess access) {
		if (changes.isEmpty()) {
			return;
		}
		this.transfers.saveAndFlush(transfer);
		String corrected = what + String.join("; ", changes);
		record(transfer, TransferActivityType.DETAILS_CHANGED, access, corrected);
		// The case was told the old facts, and what it was told cannot be altered.
		tellCase(transfer, CaseTransferEvent.CORRECTED, access, corrected + ".");
	}

	/** Tells the case the transfer belongs to, if it belongs to one. */
	private void tellCase(EquipmentTransfer transfer, CaseTransferEvent event, InstitutionAccess access,
			String whatHappened) {
		if (transfer.getCaseId() != null) {
			this.caseTimeline.recordTransfer(transfer.getCaseId(), event, access,
					transfer.described() + ". " + whatHappened);
		}
	}

	/**
	 * An end of the journey that is one of the institution's locations must exist here and
	 * still be in use. An outside place is taken as written.
	 */
	private void requireUsable(TransferPlace place) {
		if (place.locationId() != null) {
			this.organization.requireUsableLocation(place.locationId());
		}
	}

	private EquipmentTransfer load(UUID id) {
		return this.transfers.findById(id)
			.orElseThrow(() -> new NotFoundException("transfer.not-found", "No transfer has the id " + id + "."));
	}

	private LocalDate today() {
		return LocalDate.now(this.timeZone);
	}

	private Map<UUID, UnitRef> locationsOf(Stream<TransferPlace> places) {
		return this.organization
			.findLocations(places.map(TransferPlace::locationId).filter(Objects::nonNull).distinct().toList());
	}

	private static String nameOf(TransferPlace place, Map<UUID, UnitRef> locations) {
		return place.isOutside() ? place.outsidePlace() : locations.get(place.locationId()).name();
	}

	/** The journey in words: "from A to B". */
	private String route(EquipmentTransfer transfer) {
		Map<UUID, UnitRef> locations = locationsOf(Stream.of(transfer.getFrom(), transfer.getTo()));
		return "from " + nameOf(transfer.getFrom(), locations) + " to " + nameOf(transfer.getTo(), locations);
	}

	private TransferView describe(EquipmentTransfer transfer) {
		return describe(List.of(transfer)).get(0);
	}

	/**
	 * Gathers what is needed to show transfers: the people's names, the names of the locations,
	 * the cases they belong to, the transfers they are paired with and how many files each has.
	 * Each is fetched once for the whole list.
	 */
	private List<TransferView> describe(List<EquipmentTransfer> found) {
		Map<UUID, MemberRef> people = this.members
			.findByIds(found.stream().map(EquipmentTransfer::getRequestedBy).distinct().toList());
		Map<UUID, UnitRef> locations = locationsOf(
				found.stream().flatMap((transfer) -> Stream.of(transfer.getFrom(), transfer.getTo())));
		// Whoever may see transfers also sees every case, so the cases can be named to them.
		Map<UUID, CaseRef> linked = this.cases.findByIds(
				found.stream().map(EquipmentTransfer::getCaseId).filter(Objects::nonNull).distinct().toList());
		Map<UUID, AssetRef> named = this.assets.findByIds(
				found.stream().map(EquipmentTransfer::getAssetId).filter(Objects::nonNull).distinct().toList());
		Map<UUID, EquipmentTransfer> returns = openReturnsOf(found);
		Map<UUID, EquipmentTransfer> originals = originalsOf(found);
		Map<UUID, Long> fileCounts = found.isEmpty() ? Map.of()
				: this.files.countCurrentByTransferIds(found.stream().map(EquipmentTransfer::getId).toList())
					.stream()
					.collect(Collectors.toMap(FileCount::getTransferId, FileCount::getFiles));
		return found.stream()
			.map((transfer) -> new TransferView(transfer.getId(), transfer.getTransferNumber(), transfer.getStatus(),
					transfer.getItemDescription(), transfer.getItemIdentifier(), AssetLink.of(named, transfer),
					transfer.getAccessories(),
					transfer.getReason(), PlaceView.of(transfer.getFrom(), locations),
					PlaceView.of(transfer.getTo(), locations), Person.of(people.get(transfer.getRequestedBy())),
					transfer.getDispatch(), transfer.getReceipt(), transfer.getClosedReason(),
					(transfer.getCaseId() != null) ? linked.get(transfer.getCaseId()) : null,
					TransferRef.of(transfer.isReturn() ? originals.get(transfer.getReturnOf()) : null),
					TransferRef.of(returns.get(transfer.getId())),
					Whereabouts.of(transfer, returns.get(transfer.getId()), locations),
					fileCounts.getOrDefault(transfer.getId(), 0L), transfer.getVersion(), transfer.getCreatedAt(),
					transfer.getUpdatedAt()))
			.toList();
	}

	private static Specification<EquipmentTransfer> matching(TransferFilter filter) {
		return (root, query, builder) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (filter.status() != null) {
				predicates.add(builder.equal(root.get("status"), filter.status()));
			}
			if (filter.locationId() != null) {
				predicates.add(builder.or(builder.equal(root.get("fromLocationId"), filter.locationId()),
						builder.equal(root.get("toLocationId"), filter.locationId())));
			}
			if (filter.assetId() != null) {
				predicates.add(builder.equal(root.get("assetId"), filter.assetId()));
			}
			if (filter.caseId() != null) {
				predicates.add(builder.equal(root.get("caseId"), filter.caseId()));
			}
			if (StringUtils.hasText(filter.search())) {
				String pattern = "%" + escapeLike(filter.search().strip().toLowerCase(Locale.ROOT)) + "%";
				predicates.add(builder.or(builder.like(builder.lower(root.get("transferNumber")), pattern, '\\'),
						builder.like(builder.lower(root.get("itemDescription")), pattern, '\\'),
						builder.like(builder.lower(root.get("itemIdentifier")), pattern, '\\'),
						builder.like(builder.lower(root.get("fromPlace")), pattern, '\\'),
						builder.like(builder.lower(root.get("toPlace")), pattern, '\\')));
			}
			return builder.and(predicates.toArray(Predicate[]::new));
		};
	}

	/** Makes the characters that mean "anything" in a LIKE pattern match only themselves. */
	private static String escapeLike(String text) {
		return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	/**
	 * What to narrow the list of transfers by. Every part is optional.
	 *
	 * @param locationId only transfers coming from or going to this location
	 * @param caseId only transfers that belong to this case
	 * @param assetId only transfers that move this asset
	 * @param search text to find in the transfer number, the item, its serial or inventory
	 * number, or an outside place
	 */
	record TransferFilter(TransferStatus status, UUID locationId, UUID caseId, UUID assetId, String search) {
	}

	/** A person, by their membership of the institution. */
	record Person(UUID membershipId, String displayName) {

		static Person of(MemberRef member) {
			return (member != null) ? new Person(member.membershipId(), member.displayName()) : null;
		}

	}

	/**
	 * One end of a transfer as shown to people.
	 *
	 * @param locationId the institution's location; absent for an outside place
	 * @param code the location's code; absent for an outside place
	 * @param name the location's name, or the outside place as it was written
	 * @param outside whether this is a place that is not the institution's
	 */
	record PlaceView(UUID locationId, String code, String name, boolean outside) {

		static PlaceView of(TransferPlace place, Map<UUID, UnitRef> locations) {
			if (place.isOutside()) {
				return new PlaceView(null, null, place.outsidePlace(), true);
			}
			UnitRef location = locations.get(place.locationId());
			return new PlaceView(location.id(), location.code(), location.name(), false);
		}

	}

	/**
	 * Where the item is and who holds it. Nothing is stored for this: it is worked out from
	 * what the transfer says, and from the transfer that takes the item back once that one has
	 * left.
	 *
	 * @param place where the item is; absent while it is on its way
	 * @param heldBy who has it, as far as was written down: whoever carries it while it is on
	 * its way; once it has arrived, whoever took it in or was handed it back
	 * @param since the day it left, while on its way; the day it arrived, once it has
	 * @param summary the same in one sentence
	 */
	record Whereabouts(State state, PlaceView place, String heldBy, LocalDate since, String summary) {

		enum State {

			/** The item has not left. */
			AT_ORIGIN,

			/** The item has left and has not arrived. */
			IN_TRANSIT,

			/** The item has arrived. */
			AT_DESTINATION,

			/** The item arrived, and is now on its way back with another transfer. */
			RETURNING,

			/** The item arrived, and has since been taken back to where it came from. */
			RETURNED

		}

		/**
		 * @param back the transfer taking this transfer's item back, if there is one that
		 * still stands
		 * @return {@code null} for a transfer entered by mistake, which says nothing true
		 */
		static Whereabouts of(EquipmentTransfer transfer, EquipmentTransfer back, Map<UUID, UnitRef> locations) {
			if (transfer.getStatus() == TransferStatus.RECEIVED && back != null && back.getStatus().hasLeft()) {
				// The item is no longer where this transfer left it: the way back knows better.
				Whereabouts onward = of(back, null, locations);
				return new Whereabouts(
						(back.getStatus() == TransferStatus.RECEIVED) ? State.RETURNED : State.RETURNING,
						onward.place(), onward.heldBy(), onward.since(),
						"Sent back with " + back.getTransferNumber() + ". " + onward.summary());
			}
			PlaceView from = PlaceView.of(transfer.getFrom(), locations);
			PlaceView to = PlaceView.of(transfer.getTo(), locations);
			TransferDispatch dispatch = transfer.getDispatch();
			TransferReceipt receipt = transfer.getReceipt();
			return switch (transfer.getStatus()) {
				case REQUESTED -> new Whereabouts(State.AT_ORIGIN, from, null, null,
						"At " + from.name() + ". Not yet dispatched to " + to.name() + ".");
				case CANCELLED -> new Whereabouts(State.AT_ORIGIN, from, null, null,
						"At " + from.name() + ". The transfer to " + to.name() + " was cancelled.");
				case DISPATCHED -> new Whereabouts(State.IN_TRANSIT, null, dispatch.carriedBy(),
						dispatch.dispatchedOn(),
						"On its way from " + from.name() + " to " + to.name() + " since " + dispatch.dispatchedOn()
								+ ((dispatch.carriedBy() != null) ? ", carried by " + dispatch.carriedBy() : "")
								+ ".");
				case RECEIVED -> new Whereabouts(State.AT_DESTINATION, to,
						(receipt.handedBackTo() != null) ? receipt.handedBackTo() : receipt.receivedBy(),
						receipt.receivedOn(),
						"At " + to.name() + " since " + receipt.receivedOn() + ", received by " + receipt.receivedBy()
								+ ((receipt.handedBackTo() != null) ? ", handed back to " + receipt.handedBackTo()
										: "")
								+ ".");
				case WITHDRAWN -> null;
			};
		}

	}

	/**
	 * The asset a transfer moves, named briefly.
	 *
	 * @param assetNumber what the register calls it, such as {@code AST-0042}
	 */
	record AssetLink(UUID id, String assetNumber) {

		static AssetLink of(Map<UUID, AssetRef> named, EquipmentTransfer transfer) {
			AssetRef asset = (transfer.getAssetId() != null) ? named.get(transfer.getAssetId()) : null;
			return (asset != null) ? new AssetLink(asset.id(), asset.assetNumber()) : null;
		}

	}

	/** Another transfer, named briefly: the one this is the return of, or the one taking the item back. */
	record TransferRef(UUID id, String transferNumber, TransferStatus status) {

		static TransferRef of(EquipmentTransfer transfer) {
			return (transfer != null)
					? new TransferRef(transfer.getId(), transfer.getTransferNumber(), transfer.getStatus()) : null;
		}

	}

	/**
	 * A transfer as shown to someone who may see it.
	 *
	 * @param transferNumber what people quote, such as {@code TR-2026-0015}
	 * @param itemIdentifier the item's serial or inventory number
	 * @param asset the asset in the register that is being moved, if the transfer names one
	 * @param accessories what travels with the item
	 * @param dispatch what was recorded when the item left; absent until it has
	 * @param receipt what was recorded when the item arrived; absent until it has
	 * @param closedReason why the transfer was cancelled or withdrawn
	 * @param linkedCase the case the transfer belongs to, if any
	 * @param returnOf the transfer this one is the way back of, if it is a return
	 * @param returnTransfer the transfer taking this one's item back, if one was asked for and
	 * was neither cancelled nor withdrawn
	 * @param whereabouts where the item is; absent for a withdrawn transfer
	 * @param fileCount how many files the transfer has, not counting withdrawn ones
	 */
	record TransferView(UUID id, String transferNumber, TransferStatus status, String itemDescription,
			String itemIdentifier, AssetLink asset, String accessories, String reason, PlaceView from, PlaceView to,
			Person requestedBy, TransferDispatch dispatch, TransferReceipt receipt, String closedReason,
			CaseRef linkedCase, TransferRef returnOf, TransferRef returnTransfer, Whereabouts whereabouts,
			long fileCount, long version, Instant createdAt, Instant updatedAt) {
	}

	/**
	 * What someone following a case is shown of one of its transfers.
	 *
	 * @param returnOf the transfer this one is the way back of, if it is a return
	 * @param whereabouts where the item is; absent for a withdrawn transfer
	 */
	record CaseTransfer(UUID id, String transferNumber, TransferStatus status, String itemDescription,
			String itemIdentifier, AssetLink asset, PlaceView from, PlaceView to, LocalDate dispatchedOn,
			LocalDate receivedOn, TransferRef returnOf, Whereabouts whereabouts) {
	}

	/**
	 * One entry of a transfer's history.
	 *
	 * @param note what changed, or the reason given; absent when the kind of entry says it all
	 */
	record HistoryEntry(UUID id, TransferActivityType type, Person actor, Instant occurredAt, String note) {
	}

}
