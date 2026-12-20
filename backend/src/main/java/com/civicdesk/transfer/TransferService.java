package com.civicdesk.transfer;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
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
import jakarta.persistence.criteria.Predicate;

import org.springframework.beans.factory.annotation.Value;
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

	private final TransferNumbers numbers;

	private final MemberDirectory members;

	private final OrganizationDirectory organization;

	private final CaseDirectory cases;

	private final CaseTimeline caseTimeline;

	private final ZoneId timeZone;

	/** @param timeZone decides what "today" is when a date is checked against it */
	TransferService(EquipmentTransferRepository transfers, TransferActivityRepository activities,
			TransferNumbers numbers, MemberDirectory members, OrganizationDirectory organization, CaseDirectory cases,
			CaseTimeline caseTimeline, @Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.transfers = transfers;
		this.activities = activities;
		this.numbers = numbers;
		this.members = members;
		this.organization = organization;
		this.cases = cases;
		this.caseTimeline = caseTimeline;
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
		TransferDetails filed = withItem(details, caseId);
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
		List<String> changes = transfer.changeDetails(details, (place) -> nameOf(place, locations));
		if (!changes.isEmpty()) {
			this.transfers.saveAndFlush(transfer);
			record(transfer, TransferActivityType.DETAILS_CHANGED, access, String.join("; ", changes));
		}
		return describe(transfer);
	}

	/**
	 * Records that the item has left: when, who handed it over and who carries it. The first
	 * time, this is what marks the transfer as dispatched, and its case is told. After that it
	 * corrects what was recorded, and the case is told of the correction.
	 */
	@Transactional
	TransferView dispatch(UUID id, TransferDispatch dispatch, InstitutionAccess access) {
		EquipmentTransfer transfer = load(id);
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
		tellCase(transfer, CaseTransferEvent.DISPATCHED, access,
				"Dispatched on " + dispatch.dispatchedOn() + " " + route(transfer) + who + ".");
		return describe(transfer);
	}

	/**
	 * Records that the item has arrived: when, and who took it in. The first time, this is what
	 * marks the transfer as received, and its case is told. After that it corrects what was
	 * recorded, and the case is told of the correction.
	 */
	@Transactional
	TransferView receive(UUID id, TransferReceipt receipt, InstitutionAccess access) {
		EquipmentTransfer transfer = load(id);
		if (transfer.getStatus() == TransferStatus.RECEIVED) {
			List<String> changes = transfer.correctReceipt(receipt, today());
			noteCorrection(transfer, "Receipt corrected. ", changes, access);
			return describe(transfer);
		}
		transfer.receive(receipt, today());
		this.transfers.saveAndFlush(transfer);
		record(transfer, TransferActivityType.RECEIVED, access,
				"Received on " + receipt.receivedOn() + " by " + receipt.receivedBy());
		Map<UUID, UnitRef> locations = locationsOf(Stream.of(transfer.getTo()));
		tellCase(transfer, CaseTransferEvent.RECEIVED, access, "Received on " + receipt.receivedOn() + " at "
				+ nameOf(transfer.getTo(), locations) + " by " + receipt.receivedBy() + ".");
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

	/** Marks a transfer as entered by mistake. It stays on record with the reason. */
	@Transactional
	TransferView withdraw(UUID id, String reason, InstitutionAccess access) {
		EquipmentTransfer transfer = load(id);
		transfer.withdraw(reason);
		this.transfers.saveAndFlush(transfer);
		record(transfer, TransferActivityType.WITHDRAWN, access, transfer.getClosedReason());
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
		return found.stream()
			.map((transfer) -> new CaseTransfer(transfer.getId(), transfer.getTransferNumber(), transfer.getStatus(),
					transfer.getItemDescription(), transfer.getItemIdentifier(),
					PlaceView.of(transfer.getFrom(), locations), PlaceView.of(transfer.getTo(), locations),
					(transfer.getDispatch() != null) ? transfer.getDispatch().dispatchedOn() : null,
					(transfer.getReceipt() != null) ? transfer.getReceipt().receivedOn() : null,
					Whereabouts.of(transfer, locations)))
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
	private TransferDetails withItem(TransferDetails details, UUID caseId) {
		if (details.itemDescription() != null) {
			return details;
		}
		if (caseId == null) {
			throw itemRequired();
		}
		CaseEquipment equipment = this.cases.findEquipment(caseId).orElseThrow(TransferService::itemRequired);
		return new TransferDetails(equipment.description(),
				(details.itemIdentifier() != null) ? details.itemIdentifier() : equipment.identifier(),
				details.accessories(), details.reason(), details.from(), details.to());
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
		tellCase(transfer, CaseTransferEvent.LINKED, access, Whereabouts.of(transfer, locations).summary());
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
	 * Gathers what is needed to show transfers: the people's names, the names of the locations
	 * and the cases they belong to. Each is fetched once for the whole list.
	 */
	private List<TransferView> describe(List<EquipmentTransfer> found) {
		Map<UUID, MemberRef> people = this.members
			.findByIds(found.stream().map(EquipmentTransfer::getRequestedBy).distinct().toList());
		Map<UUID, UnitRef> locations = locationsOf(
				found.stream().flatMap((transfer) -> Stream.of(transfer.getFrom(), transfer.getTo())));
		// Whoever may see transfers also sees every case, so the cases can be named to them.
		Map<UUID, CaseRef> linked = this.cases.findByIds(
				found.stream().map(EquipmentTransfer::getCaseId).filter(Objects::nonNull).distinct().toList());
		return found.stream()
			.map((transfer) -> new TransferView(transfer.getId(), transfer.getTransferNumber(), transfer.getStatus(),
					transfer.getItemDescription(), transfer.getItemIdentifier(), transfer.getAccessories(),
					transfer.getReason(), PlaceView.of(transfer.getFrom(), locations),
					PlaceView.of(transfer.getTo(), locations), Person.of(people.get(transfer.getRequestedBy())),
					transfer.getDispatch(), transfer.getReceipt(), transfer.getClosedReason(),
					(transfer.getCaseId() != null) ? linked.get(transfer.getCaseId()) : null,
					Whereabouts.of(transfer, locations), transfer.getVersion(), transfer.getCreatedAt(),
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
	 * @param search text to find in the transfer number, the item, its serial or inventory
	 * number, or an outside place
	 */
	record TransferFilter(TransferStatus status, UUID locationId, UUID caseId, String search) {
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
	 * Where the item is and who holds it, going by this transfer alone. Nothing is stored for
	 * this: it is worked out from what the transfer says.
	 *
	 * @param place where the item is; absent while it is on its way
	 * @param heldBy who has it, as far as was written down: whoever carries it while it is on
	 * its way, whoever took it in once it has arrived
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
			AT_DESTINATION

		}

		/** @return {@code null} for a transfer entered by mistake, which says nothing true */
		static Whereabouts of(EquipmentTransfer transfer, Map<UUID, UnitRef> locations) {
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
				case RECEIVED -> new Whereabouts(State.AT_DESTINATION, to, receipt.receivedBy(), receipt.receivedOn(),
						"At " + to.name() + " since " + receipt.receivedOn() + ", received by " + receipt.receivedBy()
								+ ".");
				case WITHDRAWN -> null;
			};
		}

	}

	/**
	 * A transfer as shown to someone who may see it.
	 *
	 * @param transferNumber what people quote, such as {@code TR-2026-0015}
	 * @param itemIdentifier the item's serial or inventory number
	 * @param accessories what travels with the item
	 * @param dispatch what was recorded when the item left; absent until it has
	 * @param receipt what was recorded when the item arrived; absent until it has
	 * @param closedReason why the transfer was cancelled or withdrawn
	 * @param linkedCase the case the transfer belongs to, if any
	 * @param whereabouts where the item is; absent for a withdrawn transfer
	 */
	record TransferView(UUID id, String transferNumber, TransferStatus status, String itemDescription,
			String itemIdentifier, String accessories, String reason, PlaceView from, PlaceView to,
			Person requestedBy, TransferDispatch dispatch, TransferReceipt receipt, String closedReason,
			CaseRef linkedCase, Whereabouts whereabouts, long version, Instant createdAt, Instant updatedAt) {
	}

	/**
	 * What someone following a case is shown of one of its transfers.
	 *
	 * @param whereabouts where the item is; absent for a withdrawn transfer
	 */
	record CaseTransfer(UUID id, String transferNumber, TransferStatus status, String itemDescription,
			String itemIdentifier, PlaceView from, PlaceView to, LocalDate dispatchedOn, LocalDate receivedOn,
			Whereabouts whereabouts) {
	}

	/**
	 * One entry of a transfer's history.
	 *
	 * @param note what changed, or the reason given; absent when the kind of entry says it all
	 */
	record HistoryEntry(UUID id, TransferActivityType type, Person actor, Instant occurredAt, String note) {
	}

}
