package com.civicdesk.transfer;

import java.time.Instant;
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
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.InstitutionAccess;
import jakarta.persistence.criteria.Predicate;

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
 * transaction, so the history can never disagree with the transfer.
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

	TransferService(EquipmentTransferRepository transfers, TransferActivityRepository activities,
			TransferNumbers numbers, MemberDirectory members, OrganizationDirectory organization) {
		this.transfers = transfers;
		this.activities = activities;
		this.numbers = numbers;
		this.members = members;
		this.organization = organization;
	}

	/** Asks for a piece of equipment to be moved, and gives the transfer the next number. */
	@Transactional
	TransferView request(TransferDetails details, InstitutionAccess access) {
		requireUsable(details.from());
		requireUsable(details.to());
		EquipmentTransfer requested = this.transfers
			.saveAndFlush(EquipmentTransfer.request(this.numbers.next(), details, access.membershipId()));
		this.activities.save(TransferActivity.of(requested.getId(), TransferActivityType.REQUESTED,
				access.membershipId(), null));
		return describe(requested);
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
		// A location that has gone out of use since may stay; only a newly chosen one is checked.
		if (!details.from().equals(transfer.getFrom())) {
			requireUsable(details.from());
		}
		if (!details.to().equals(transfer.getTo())) {
			requireUsable(details.to());
		}
		Map<UUID, UnitRef> locations = locationsOf(
				Stream.of(transfer.getFrom(), transfer.getTo(), details.from(), details.to()));
		List<String> changes = transfer.changeDetails(details, (place) -> nameOf(place, locations));
		if (!changes.isEmpty()) {
			this.transfers.saveAndFlush(transfer);
			this.activities.save(TransferActivity.of(transfer.getId(), TransferActivityType.DETAILS_CHANGED,
					access.membershipId(), String.join("; ", changes)));
		}
		return describe(transfer);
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

	private Map<UUID, UnitRef> locationsOf(Stream<TransferPlace> places) {
		return this.organization
			.findLocations(places.map(TransferPlace::locationId).filter(Objects::nonNull).distinct().toList());
	}

	private static String nameOf(TransferPlace place, Map<UUID, UnitRef> locations) {
		return place.isOutside() ? place.outsidePlace() : locations.get(place.locationId()).name();
	}

	private TransferView describe(EquipmentTransfer transfer) {
		return describe(List.of(transfer)).get(0);
	}

	/**
	 * Gathers what is needed to show transfers: the people's names and the names of the
	 * locations. Each is fetched once for the whole list.
	 */
	private List<TransferView> describe(List<EquipmentTransfer> found) {
		Map<UUID, MemberRef> people = this.members
			.findByIds(found.stream().map(EquipmentTransfer::getRequestedBy).distinct().toList());
		Map<UUID, UnitRef> locations = locationsOf(
				found.stream().flatMap((transfer) -> Stream.of(transfer.getFrom(), transfer.getTo())));
		return found.stream()
			.map((transfer) -> new TransferView(transfer.getId(), transfer.getTransferNumber(), transfer.getStatus(),
					transfer.getItemDescription(), transfer.getItemIdentifier(), transfer.getAccessories(),
					transfer.getReason(), PlaceView.of(transfer.getFrom(), locations),
					PlaceView.of(transfer.getTo(), locations), Person.of(people.get(transfer.getRequestedBy())),
					transfer.getVersion(), transfer.getCreatedAt(), transfer.getUpdatedAt()))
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
	 * @param search text to find in the transfer number, the item, its serial or inventory
	 * number, or an outside place
	 */
	record TransferFilter(TransferStatus status, UUID locationId, String search) {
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
	 * A transfer as shown to someone who may see it.
	 *
	 * @param transferNumber what people quote, such as {@code TR-2026-0015}
	 * @param itemIdentifier the item's serial or inventory number
	 * @param accessories what travels with the item
	 */
	record TransferView(UUID id, String transferNumber, TransferStatus status, String itemDescription,
			String itemIdentifier, String accessories, String reason, PlaceView from, PlaceView to,
			Person requestedBy, long version, Instant createdAt, Instant updatedAt) {
	}

	/**
	 * One entry of a transfer's history.
	 *
	 * @param note what changed, or the reason given; absent when the kind of entry says it all
	 */
	record HistoryEntry(UUID id, TransferActivityType type, Person actor, Instant occurredAt, String note) {
	}

}
