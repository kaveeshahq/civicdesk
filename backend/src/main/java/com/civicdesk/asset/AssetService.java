package com.civicdesk.asset;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.organization.UnitRef;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.InstitutionAccess;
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
 * Use cases for the asset register of the current institution.
 *
 * <p>Who may call what is decided before these methods run, by the permissions on the
 * controller. Everything that changes an asset also adds to its history, in the same
 * transaction, so the history can never disagree with the entry.
 */
@Service
class AssetService {

	static final Set<String> SORTABLE_FIELDS = Set.of("createdAt", "assetNumber", "description", "purchasedOn",
			"warrantyUntil");

	static final String HISTORY_SORT_FIELD = "occurredAt";

	/** The index that lets an inventory number be carried by one asset only. */
	private static final String INVENTORY_NUMBER_INDEX = "uq_asset_inventory_number";

	private final AssetRepository assets;

	private final AssetActivityRepository activities;

	private final AssetNumbers numbers;

	private final MemberDirectory members;

	private final OrganizationDirectory organization;

	private final ZoneId timeZone;

	/** @param timeZone decides what "today" is when a date is checked against it */
	AssetService(AssetRepository assets, AssetActivityRepository activities, AssetNumbers numbers,
			MemberDirectory members, OrganizationDirectory organization,
			@Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.assets = assets;
		this.activities = activities;
		this.numbers = numbers;
		this.members = members;
		this.organization = organization;
		this.timeZone = ZoneId.of(timeZone);
	}

	/**
	 * Enters a piece of equipment in the register, and gives it the next asset number.
	 * @param status what it is being used for; in store if not said
	 * @param condition the state it is in; good if not said
	 * @param locationId where it is kept; must be a location of this institution still in use
	 */
	@Transactional
	AssetView register(AssetDetails details, AssetStatus status, AssetCondition condition, UUID locationId,
			InstitutionAccess access) {
		this.organization.requireUsableLocation(locationId);
		requireInventoryNumberFree(details.inventoryNumber(), null);
		Asset asset = Asset.register(this.numbers.next(), details, (status != null) ? status : AssetStatus.IN_STORE,
				(condition != null) ? condition : AssetCondition.GOOD, locationId, access.membershipId(), today());
		save(asset);
		record(asset, AssetActivityType.REGISTERED, access, null);
		return describe(asset);
	}

	@Transactional(readOnly = true)
	AssetView get(UUID id) {
		return describe(load(id));
	}

	@Transactional(readOnly = true)
	Page<AssetView> search(AssetFilter filter, Pageable pageable) {
		for (Sort.Order order : pageable.getSort()) {
			if (!SORTABLE_FIELDS.contains(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. Sortable fields: " + String.join(", ", SORTABLE_FIELDS.stream().sorted().toList()) + ".");
			}
		}
		Page<Asset> page = this.assets.findAll(matching(filter, today()), pageable);
		List<AssetView> views = describe(page.getContent());
		return page.map((asset) -> views.get(page.getContent().indexOf(asset)));
	}

	/**
	 * Corrects what an asset's entry says, and writes what changed into its history. Sending
	 * the same details again changes nothing and records nothing.
	 * @param expectedVersion the version the caller last read
	 */
	@Transactional
	AssetView changeDetails(UUID id, long expectedVersion, AssetDetails details, InstitutionAccess access) {
		Asset asset = load(id);
		if (asset.getVersion() != expectedVersion) {
			throw new ConflictException("asset.stale-version",
					"The asset was changed after you loaded it. Reload it and apply your changes again.");
		}
		asset.requireOpen();
		requireInventoryNumberFree(details.inventoryNumber(), asset);
		List<String> changes = asset.changeDetails(details, today());
		if (!changes.isEmpty()) {
			save(asset);
			record(asset, AssetActivityType.DETAILS_CHANGED, access, String.join("; ", changes));
		}
		return describe(asset);
	}

	/** Marks an entry as made by mistake. It stays on record with the reason. */
	@Transactional
	AssetView withdraw(UUID id, String reason, InstitutionAccess access) {
		Asset asset = load(id);
		asset.withdraw(reason);
		save(asset);
		record(asset, AssetActivityType.WITHDRAWN, access, asset.getWithdrawnReason());
		return describe(asset);
	}

	/** Everything that has happened to an asset's entry, oldest first unless asked otherwise. */
	@Transactional(readOnly = true)
	Page<HistoryEntry> history(UUID id, Pageable pageable) {
		Asset asset = load(id);
		Sort.Direction direction = Sort.Direction.ASC;
		for (Sort.Order order : pageable.getSort()) {
			if (!HISTORY_SORT_FIELD.equals(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. A history is sorted by " + HISTORY_SORT_FIELD + " only.");
			}
			direction = order.getDirection();
		}
		// Entries written at the same instant keep the order they were written in.
		Page<AssetActivity> page = this.activities.findByAssetId(asset.getId(), PageRequest
			.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(direction, HISTORY_SORT_FIELD, "id")));
		Map<UUID, MemberRef> people = this.members
			.findByIds(page.getContent().stream().map(AssetActivity::getActor).distinct().toList());
		return page.map((activity) -> new HistoryEntry(activity.getId(), activity.getType(),
				Person.of(people.get(activity.getActor())), activity.getOccurredAt(), activity.getNote()));
	}

	/**
	 * An inventory number names one piece of equipment. Entries that were withdrawn do not
	 * count, and neither does the asset that is being corrected.
	 * @param carrier the asset that is to carry the number, if it is already in the register
	 */
	private void requireInventoryNumberFree(String inventoryNumber, Asset carrier) {
		if (inventoryNumber == null) {
			return;
		}
		this.assets.findByInventoryNumberIgnoreCaseAndStatusNot(inventoryNumber, AssetStatus.WITHDRAWN)
			.filter((holder) -> carrier == null || !holder.getId().equals(carrier.getId()))
			.ifPresent((holder) -> {
				throw inventoryNumberTaken(inventoryNumber, " by " + holder.getAssetNumber());
			});
	}

	private void save(Asset asset) {
		try {
			this.assets.saveAndFlush(asset);
		}
		catch (DataIntegrityViolationException ex) {
			String cause = ex.getMostSpecificCause().getMessage();
			if (cause != null && cause.contains(INVENTORY_NUMBER_INDEX)) {
				// Two entries with the same number at the same moment: the database let only one in.
				throw inventoryNumberTaken(asset.getInventoryNumber(), "");
			}
			throw ex;
		}
	}

	private static ConflictException inventoryNumberTaken(String inventoryNumber, String byWhom) {
		return new ConflictException("asset.inventory-number-taken", "The inventory number " + inventoryNumber
				+ " is already carried" + byWhom + ". An inventory number names one piece of equipment.");
	}

	private void record(Asset asset, AssetActivityType type, InstitutionAccess access, String note) {
		this.activities.save(AssetActivity.of(asset.getId(), type, access.membershipId(), note));
	}

	private Asset load(UUID id) {
		return this.assets.findById(id)
			.orElseThrow(() -> new NotFoundException("asset.not-found", "No asset has the id " + id + "."));
	}

	private LocalDate today() {
		return LocalDate.now(this.timeZone);
	}

	private AssetView describe(Asset asset) {
		return describe(List.of(asset)).get(0);
	}

	/**
	 * Gathers what is needed to show assets: the people's names and the names of the
	 * locations. Each is fetched once for the whole list.
	 */
	private List<AssetView> describe(List<Asset> found) {
		Map<UUID, MemberRef> people = this.members
			.findByIds(found.stream().map(Asset::getRegisteredBy).distinct().toList());
		Map<UUID, UnitRef> locations = this.organization
			.findLocations(found.stream().map(Asset::getLocationId).distinct().toList());
		LocalDate today = today();
		return found.stream()
			.map((asset) -> new AssetView(asset.getId(), asset.getAssetNumber(), asset.getStatus(),
					asset.getCategory(), asset.getDescription(), asset.getInventoryNumber(), asset.getSerialNumber(),
					asset.getCondition(), LocationView.of(locations.get(asset.getLocationId())),
					asset.getPurchasedOn(), asset.getSupplier(), asset.getPurchaseCost(),
					asset.getPurchaseReference(), asset.getWarrantyUntil(), asset.warrantyState(today),
					asset.getNotes(), Person.of(people.get(asset.getRegisteredBy())), asset.getWithdrawnReason(),
					asset.getVersion(), asset.getCreatedAt(), asset.getUpdatedAt()))
			.toList();
	}

	private static Specification<Asset> matching(AssetFilter filter, LocalDate today) {
		return (root, query, builder) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (filter.status() != null) {
				predicates.add(builder.equal(root.get("status"), filter.status()));
			}
			if (filter.category() != null) {
				predicates.add(builder.equal(root.get("category"), filter.category()));
			}
			if (filter.condition() != null) {
				predicates.add(builder.equal(root.get("condition"), filter.condition()));
			}
			if (filter.locationId() != null) {
				predicates.add(builder.equal(root.get("locationId"), filter.locationId()));
			}
			if (filter.warranty() != null) {
				predicates.add(switch (filter.warranty()) {
					case NOT_RECORDED -> builder.isNull(root.get("warrantyUntil"));
					case UNDER_WARRANTY -> builder.greaterThanOrEqualTo(root.get("warrantyUntil"), today);
					case EXPIRED -> builder.lessThan(root.get("warrantyUntil"), today);
				});
			}
			if (StringUtils.hasText(filter.search())) {
				String pattern = "%" + escapeLike(filter.search().strip().toLowerCase(Locale.ROOT)) + "%";
				predicates.add(builder.or(builder.like(builder.lower(root.get("assetNumber")), pattern, '\\'),
						builder.like(builder.lower(root.get("description")), pattern, '\\'),
						builder.like(builder.lower(root.get("inventoryNumber")), pattern, '\\'),
						builder.like(builder.lower(root.get("serialNumber")), pattern, '\\'),
						builder.like(builder.lower(root.get("supplier")), pattern, '\\'),
						builder.like(builder.lower(root.get("purchaseReference")), pattern, '\\')));
			}
			return builder.and(predicates.toArray(Predicate[]::new));
		};
	}

	/** Makes the characters that mean "anything" in a LIKE pattern match only themselves. */
	private static String escapeLike(String text) {
		return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	/**
	 * What to narrow the register by. Every part is optional.
	 *
	 * @param locationId only assets kept at this location
	 * @param warranty only assets whose warranty is in this state today
	 * @param search text to find in the asset number, the description, the inventory or
	 * serial number, the supplier or the purchase reference
	 */
	record AssetFilter(AssetStatus status, AssetCategory category, AssetCondition condition, UUID locationId,
			WarrantyState warranty, String search) {
	}

	/** A person, by their membership of the institution. */
	record Person(UUID membershipId, String displayName) {

		static Person of(MemberRef member) {
			return (member != null) ? new Person(member.membershipId(), member.displayName()) : null;
		}

	}

	/** The location an asset is kept at, as shown to people. */
	record LocationView(UUID id, String code, String name) {

		static LocationView of(UnitRef location) {
			return new LocationView(location.id(), location.code(), location.name());
		}

	}

	/**
	 * An asset as shown to someone who may see the register.
	 *
	 * @param assetNumber what CivicDesk calls it, such as {@code AST-0042}
	 * @param inventoryNumber the number in the institution's own inventory book
	 * @param location where it is kept
	 * @param purchaseCost what it cost, in rupees
	 * @param warrantyUntil the last day of its warranty
	 * @param warrantyState whether that day has passed, as of today
	 * @param withdrawnReason why the entry was made by mistake
	 */
	record AssetView(UUID id, String assetNumber, AssetStatus status, AssetCategory category, String description,
			String inventoryNumber, String serialNumber, AssetCondition condition, LocationView location,
			LocalDate purchasedOn, String supplier, BigDecimal purchaseCost, String purchaseReference,
			LocalDate warrantyUntil, WarrantyState warrantyState, String notes, Person registeredBy,
			String withdrawnReason, long version, Instant createdAt, Instant updatedAt) {
	}

	/**
	 * One entry of an asset's history.
	 *
	 * @param note what changed, or the reason given; absent when the kind of entry says it all
	 */
	record HistoryEntry(UUID id, AssetActivityType type, Person actor, Instant occurredAt, String note) {
	}

}
