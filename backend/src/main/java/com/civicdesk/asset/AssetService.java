package com.civicdesk.asset;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.organization.UnitRef;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.ForbiddenException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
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
class AssetService implements AssetIntake {

	static final Set<String> SORTABLE_FIELDS = Set.of("createdAt", "assetNumber", "description", "purchasedOn",
			"warrantyUntil");

	static final String HISTORY_SORT_FIELD = "occurredAt";

	/** The index that lets an inventory number be carried by one asset only. */
	private static final String INVENTORY_NUMBER_INDEX = "uq_asset_inventory_number";

	private final AssetRepository assets;

	private final AssetHistory activities;

	private final AssetAssignmentRepository assignments;

	private final AssetNumbers numbers;

	private final MemberDirectory members;

	private final OrganizationDirectory organization;

	private final ZoneId timeZone;

	/** @param timeZone decides what "today" is when a date is checked against it */
	AssetService(AssetRepository assets, AssetHistory activities,
			AssetAssignmentRepository assignments, AssetNumbers numbers,
			MemberDirectory members, OrganizationDirectory organization,
			@Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.assets = assets;
		this.activities = activities;
		this.assignments = assignments;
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
		return describe(enter(details, (status != null) ? status : AssetStatus.IN_STORE,
				(condition != null) ? condition : AssetCondition.GOOD, locationId, access, null));
	}

	/**
	 * The register's own door stays shut to everyone who does not keep it, whichever module
	 * they come through.
	 */
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public AssetRef registerPurchased(PurchasedAsset purchased, InstitutionAccess access) {
		if (!access.may(Authorities.INSTITUTION_ASSET_MANAGE)) {
			throw new ForbiddenException("asset.register-not-allowed",
					"Only those who keep the asset register can enter what was bought in it.");
		}
		AssetDetails details = new AssetDetails(purchased.category(), purchased.description(),
				purchased.inventoryNumber(), purchased.serialNumber(), purchased.purchasedOn(), purchased.supplier(),
				purchased.purchaseCost(), purchased.purchaseReference(), purchased.warrantyUntil(), purchased.notes());
		Asset asset = enter(details, AssetStatus.IN_STORE, AssetCondition.GOOD, purchased.locationId(), access,
				"Bought under " + purchased.boughtUnder());
		return AssetDirectoryService.toRef(asset);
	}

	private Asset enter(AssetDetails details, AssetStatus status, AssetCondition condition, UUID locationId,
			InstitutionAccess access, String note) {
		this.organization.requireUsableLocation(locationId);
		requireInventoryNumberFree(details.inventoryNumber(), null);
		Asset asset = Asset.register(this.numbers.next(), details, status, condition, locationId,
				access.membershipId(), today());
		save(asset);
		record(asset, AssetActivityType.REGISTERED, access, note);
		return asset;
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

	/**
	 * Marks an entry as made by mistake. It stays on record with the reason, and whoever was
	 * said to hold the asset no longer is.
	 */
	@Transactional
	AssetView withdraw(UUID id, String reason, InstitutionAccess access) {
		Asset asset = load(id);
		asset.withdraw(reason);
		endAssignment(asset, today(), access);
		save(asset);
		record(asset, AssetActivityType.WITHDRAWN, access, asset.getWithdrawnReason());
		return describe(asset);
	}

	/**
	 * Gives the asset to a person, a department or both. Whoever held it before no longer
	 * does, from the same day. An asset that was waiting in store is in use from then on.
	 * Naming the holder it already has changes nothing and records nothing.
	 * @param assignedOn the day it was given; today if not said
	 */
	@Transactional
	AssetView assign(UUID id, AssetHolder holder, LocalDate assignedOn, String note, InstitutionAccess access) {
		Asset asset = load(id);
		asset.requireOpen();
		holder.requireSomebody();
		LocalDate on = notInFuture(assignedOn, "given out");
		AssetAssignment current = this.assignments.findByAssetIdAndEndedOnIsNull(asset.getId()).orElse(null);
		AssetHolder before = (current != null) ? current.getHolder() : null;
		if (holder.equals(before)) {
			return describe(asset);
		}
		// Someone who has left, or a department that has closed, may go on holding what they
		// have; only a newly chosen one is checked.
		if (holder.membershipId() != null && (before == null || !holder.membershipId().equals(before.membershipId()))) {
			requireActiveMember(holder.membershipId());
		}
		if (holder.departmentId() != null && (before == null || !holder.departmentId().equals(before.departmentId()))) {
			this.organization.requireUsableDepartment(holder.departmentId());
		}
		if (current != null) {
			// The database allows one current holder, so the old period must be closed first.
			current.end(on, access.membershipId());
			this.assignments.saveAndFlush(current);
		}
		this.assignments.save(AssetAssignment.start(asset.getId(), holder, on, note, access.membershipId()));
		asset.handedOut();
		save(asset);
		record(asset, AssetActivityType.ASSIGNED, access, "To " + inWords(holder) + " from " + on
				+ ((before != null) ? ", taken over from " + inWords(before) : "") + sentence(note));
		return describe(asset);
	}

	/**
	 * Takes the asset back from whoever holds it. One that was in use is in store from then on.
	 * @param endedOn the day it was taken back; today if not said
	 */
	@Transactional
	AssetView unassign(UUID id, LocalDate endedOn, String note, InstitutionAccess access) {
		Asset asset = load(id);
		asset.requireOpen();
		AssetAssignment current = this.assignments.findByAssetIdAndEndedOnIsNull(asset.getId())
			.orElseThrow(() -> new ConflictException("asset.not-assigned",
					"Nobody holds this asset, so there is nothing to take back."));
		LocalDate on = notInFuture(endedOn, "taken back");
		current.end(on, access.membershipId());
		this.assignments.saveAndFlush(current);
		asset.takenBack();
		save(asset);
		record(asset, AssetActivityType.UNASSIGNED, access,
				"From " + inWords(current.getHolder()) + " on " + on + sentence(note));
		return describe(asset);
	}

	/** Everyone who has held the asset, the latest first. */
	@Transactional(readOnly = true)
	List<AssignmentView> assignments(UUID id) {
		Asset asset = load(id);
		List<AssetAssignment> periods = this.assignments.findByAssetIdOrderByAssignedOnDescCreatedAtDesc(asset.getId());
		Names names = namesFor(List.of(), periods);
		return periods.stream().map((period) -> AssignmentView.of(period, names)).toList();
	}

	/**
	 * Says where the asset is kept now. Saying where it already is changes nothing and records
	 * nothing.
	 */
	@Transactional
	AssetView move(UUID id, UUID locationId, String note, InstitutionAccess access) {
		Asset asset = load(id);
		asset.requireOpen();
		UUID from = asset.getLocationId();
		AssetAway away = asset.getAway();
		// The word of whoever keeps the register is final: it also ends being shown as away.
		String wasAway = (away != null) ? " (was shown as " + away.inWords() + ")" : "";
		if (!locationId.equals(from)) {
			UnitRef to = this.organization.requireUsableLocation(locationId);
			String fromName = this.organization.findLocation(from).map(UnitRef::name).orElse("(unknown)");
			asset.moveTo(locationId);
			save(asset);
			record(asset, AssetActivityType.MOVED, access, fromName + " → " + to.name() + wasAway + sentence(note));
		}
		else if (asset.moveTo(locationId)) {
			String name = this.organization.findLocation(from).map(UnitRef::name).orElse("(unknown)");
			save(asset);
			record(asset, AssetActivityType.MOVED, access, "Back at " + name + wasAway + sentence(note));
		}
		return describe(asset);
	}

	/** Says what the asset is being used for now: in use, in store or under repair. */
	@Transactional
	AssetView changeStatus(UUID id, AssetStatus status, String note, InstitutionAccess access) {
		Asset asset = load(id);
		boolean held = this.assignments.findByAssetIdAndEndedOnIsNull(asset.getId()).isPresent();
		String change = asset.changeStatus(status, held);
		if (change != null) {
			save(asset);
			record(asset, AssetActivityType.STATUS_CHANGED, access, change + sentence(note));
		}
		return describe(asset);
	}

	/** Says what state the asset was found in. */
	@Transactional
	AssetView changeCondition(UUID id, AssetCondition condition, String note, InstitutionAccess access) {
		Asset asset = load(id);
		String change = asset.changeCondition(condition);
		if (change != null) {
			save(asset);
			record(asset, AssetActivityType.CONDITION_CHANGED, access, change + sentence(note));
		}
		return describe(asset);
	}

	/**
	 * Records that the asset has left the institution for good. Whoever held it no longer does,
	 * from the day it left. The entry stays on record and can no longer change.
	 */
	@Transactional
	AssetView dispose(UUID id, AssetDisposal disposal, InstitutionAccess access) {
		Asset asset = load(id);
		asset.dispose(disposal, today());
		endAssignment(asset, disposal.disposedOn(), access);
		save(asset);
		record(asset, AssetActivityType.DISPOSED, access,
				disposal.method().label() + " on " + disposal.disposedOn() + ". " + disposal.reason()
						+ ((disposal.reference() != null) ? " (" + disposal.reference() + ")" : ""));
		return describe(asset);
	}

	/** The equipment the caller holds now, by asset number. Open to every member. */
	@Transactional(readOnly = true)
	List<HeldAsset> heldBy(InstitutionAccess access) {
		return held(this.assignments.findByHolderMembershipIdAndEndedOnIsNull(access.membershipId())).stream()
			.sorted(Comparator.comparing(HeldAsset::assetNumber))
			.toList();
	}

	/**
	 * The equipment the caller's own department has now, the most recently given out first. A
	 * member who is placed in no department is shown nothing.
	 */
	@Transactional(readOnly = true)
	Page<HeldAsset> heldByDepartmentOf(InstitutionAccess access, Pageable pageable) {
		if (access.departmentId() == null) {
			return Page.empty(pageable);
		}
		Page<AssetAssignment> page = this.assignments.findByDepartmentIdAndEndedOnIsNull(access.departmentId(),
				PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
						Sort.by(Sort.Direction.DESC, "assignedOn", "id")));
		List<HeldAsset> views = held(page.getContent());
		return page.map((assignment) -> views.get(page.getContent().indexOf(assignment)));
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

	/**
	 * @param day the day something is said to have happened; today if not said
	 * @param what what happened, for the message
	 */
	private LocalDate notInFuture(LocalDate day, String what) {
		LocalDate today = today();
		if (day == null) {
			return today;
		}
		if (day.isAfter(today)) {
			throw new InvalidRequestException("asset.date-in-future",
					"An asset cannot have been " + what + " in the future.");
		}
		return day;
	}

	/** An asset is given to someone who works here now. */
	private void requireActiveMember(UUID membershipId) {
		MemberRef member = this.members.find(membershipId)
			.orElseThrow(() -> new NotFoundException("membership.not-found",
					"No member has the id " + membershipId + "."));
		if (!member.active()) {
			throw new ConflictException("asset.holder-not-active", member.displayName()
					+ " is not an active member of the institution, so nothing new can be given to them.");
		}
	}

	/** Whoever holds the asset no longer does, from the given day. */
	private void endAssignment(Asset asset, LocalDate on, InstitutionAccess access) {
		this.assignments.findByAssetIdAndEndedOnIsNull(asset.getId()).ifPresent((current) -> {
			current.end(on, access.membershipId());
			this.assignments.saveAndFlush(current);
		});
	}

	/** A holder as written in an asset's history: "Sunil Fernando (Finance Division)". */
	private String inWords(AssetHolder holder) {
		String person = holder.name();
		if (holder.membershipId() != null) {
			person = this.members.find(holder.membershipId()).map(MemberRef::displayName).orElse("(unknown member)");
		}
		String department = (holder.departmentId() != null) ? this.organization.findDepartment(holder.departmentId())
			.map(UnitRef::name)
			.orElse("(unknown department)") : null;
		if (person == null) {
			return department;
		}
		return (department != null) ? person + " (" + department + ")" : person;
	}

	/** A note as it follows what happened: nothing, or a new sentence. */
	private static String sentence(String note) {
		String tidied = AssetDetails.tidy(note);
		return (tidied != null) ? ". " + tidied : "";
	}

	private AssetView describe(Asset asset) {
		return describe(List.of(asset)).get(0);
	}

	/**
	 * Gathers what is needed to show assets: who holds each one, the people's names and the
	 * names of the locations and departments. Each is fetched once for the whole list.
	 */
	private List<AssetView> describe(List<Asset> found) {
		Map<UUID, AssetAssignment> holders = currentHoldersOf(found);
		Names names = namesFor(found, holders.values());
		LocalDate today = today();
		return found.stream().map((asset) -> {
			AssetAssignment held = holders.get(asset.getId());
			return new AssetView(asset.getId(), asset.getAssetNumber(), asset.getStatus(), asset.getCategory(),
					asset.getDescription(), asset.getInventoryNumber(), asset.getSerialNumber(), asset.getCondition(),
					names.location(asset.getLocationId()), asset.getAway(),
					(held != null) ? AssignmentView.of(held, names) : null,
					asset.getPurchasedOn(), asset.getSupplier(), asset.getPurchaseCost(),
					asset.getPurchaseReference(), asset.getWarrantyUntil(), asset.warrantyState(today),
					asset.getNotes(), names.person(asset.getRegisteredBy()), asset.getWithdrawnReason(),
					asset.getDisposal(), asset.getVersion(), asset.getCreatedAt(), asset.getUpdatedAt());
		}).toList();
	}

	/** The assets behind the given current assignments, as shown to whoever holds them. */
	private List<HeldAsset> held(List<AssetAssignment> current) {
		Map<UUID, Asset> found = this.assets
			.findAllById(current.stream().map(AssetAssignment::getAssetId).toList())
			.stream()
			.collect(Collectors.toMap(Asset::getId, Function.identity()));
		Names names = namesFor(found.values(), current);
		return current.stream().map((assignment) -> {
			Asset asset = found.get(assignment.getAssetId());
			return new HeldAsset(asset.getId(), asset.getAssetNumber(), asset.getStatus(), asset.getCategory(),
					asset.getDescription(), asset.getInventoryNumber(), asset.getSerialNumber(), asset.getCondition(),
					names.location(asset.getLocationId()), asset.getAway(), names.holder(assignment),
					names.department(assignment.getDepartmentId()), assignment.getAssignedOn());
		}).toList();
	}

	private Map<UUID, AssetAssignment> currentHoldersOf(List<Asset> found) {
		if (found.isEmpty()) {
			return Map.of();
		}
		return this.assignments.findByAssetIdInAndEndedOnIsNull(found.stream().map(Asset::getId).toList())
			.stream()
			.collect(Collectors.toMap(AssetAssignment::getAssetId, Function.identity()));
	}

	/** Looks up, once, every name needed to show the given assets and assignments. */
	private Names namesFor(Collection<Asset> found, Collection<AssetAssignment> periods) {
		Set<UUID> people = new HashSet<>();
		Set<UUID> departments = new HashSet<>();
		for (Asset asset : found) {
			people.add(asset.getRegisteredBy());
		}
		for (AssetAssignment period : periods) {
			people.add(period.getAssignedBy());
			people.add(period.getHolderMembershipId());
			people.add(period.getEndedBy());
			departments.add(period.getDepartmentId());
		}
		people.remove(null);
		departments.remove(null);
		return new Names(this.members.findByIds(people),
				this.organization.findLocations(found.stream().map(Asset::getLocationId).distinct().toList()),
				this.organization.findDepartments(departments));
	}

	private static Specification<Asset> matching(AssetFilter filter, LocalDate today) {
		return (root, query, builder) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (filter.status() != null) {
				predicates.add(builder.equal(root.get("status"), filter.status()));
			}
			if (filter.inRegister()) {
				predicates.add(builder.not(root.get("status").in(AssetStatus.DISPOSED, AssetStatus.WITHDRAWN)));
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
			if (filter.holderMembershipId() != null || filter.departmentId() != null) {
				predicates.add(root.get("id").in(heldNow(query, builder, (assignment) -> {
					List<Predicate> by = new ArrayList<>();
					if (filter.holderMembershipId() != null) {
						by.add(builder.equal(assignment.get("holderMembershipId"), filter.holderMembershipId()));
					}
					if (filter.departmentId() != null) {
						by.add(builder.equal(assignment.get("departmentId"), filter.departmentId()));
					}
					return builder.and(by.toArray(Predicate[]::new));
				})));
			}
			if (filter.assigned() != null) {
				Predicate held = root.get("id").in(heldNow(query, builder, (assignment) -> builder.conjunction()));
				predicates.add(filter.assigned() ? held : builder.not(held));
			}
			if (StringUtils.hasText(filter.search())) {
				String pattern = "%" + escapeLike(filter.search().strip().toLowerCase(Locale.ROOT)) + "%";
				predicates.add(builder.or(builder.like(builder.lower(root.get("assetNumber")), pattern, '\\'),
						builder.like(builder.lower(root.get("description")), pattern, '\\'),
						builder.like(builder.lower(root.get("inventoryNumber")), pattern, '\\'),
						builder.like(builder.lower(root.get("serialNumber")), pattern, '\\'),
						builder.like(builder.lower(root.get("supplier")), pattern, '\\'),
						builder.like(builder.lower(root.get("purchaseReference")), pattern, '\\'),
						root.get("id")
							.in(heldNow(query, builder, (assignment) -> builder
								.like(builder.lower(assignment.get("holderName")), pattern, '\\')))));
			}
			return builder.and(predicates.toArray(Predicate[]::new));
		};
	}

	/** The ids of the assets that are held now by someone the given condition is true of. */
	private static Subquery<UUID> heldNow(CriteriaQuery<?> query, CriteriaBuilder builder,
			Function<Root<AssetAssignment>, Predicate> condition) {
		Subquery<UUID> held = query.subquery(UUID.class);
		Root<AssetAssignment> assignment = held.from(AssetAssignment.class);
		return held.select(assignment.get("assetId"))
			.where(builder.isNull(assignment.get("endedOn")), condition.apply(assignment));
	}

	/** Makes the characters that mean "anything" in a LIKE pattern match only themselves. */
	private static String escapeLike(String text) {
		return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	/**
	 * What to narrow the register by. Every part is optional.
	 *
	 * @param inRegister only assets the institution still has: neither disposed of nor withdrawn
	 * as a mistake
	 * @param locationId only assets kept at this location
	 * @param warranty only assets whose warranty is in this state today
	 * @param holderMembershipId only assets this member holds now
	 * @param departmentId only assets this department has now
	 * @param assigned only assets that someone holds now, or only those nobody holds
	 * @param search text to find in the asset number, the description, the inventory or
	 * serial number, the supplier, the purchase reference, or the name of a holder who is not
	 * a member
	 */
	record AssetFilter(AssetStatus status, boolean inRegister, AssetCategory category, AssetCondition condition,
			UUID locationId, WarrantyState warranty, UUID holderMembershipId, UUID departmentId, Boolean assigned,
			String search) {
	}

	/** The names behind the ids on assets and assignments, looked up once for a whole list. */
	private record Names(Map<UUID, MemberRef> members, Map<UUID, UnitRef> locations,
			Map<UUID, UnitRef> departments) {

		Person person(UUID membershipId) {
			return (membershipId != null) ? Person.of(this.members.get(membershipId)) : null;
		}

		LocationView location(UUID locationId) {
			return LocationView.of(this.locations.get(locationId));
		}

		DepartmentView department(UUID departmentId) {
			UnitRef department = (departmentId != null) ? this.departments.get(departmentId) : null;
			return (department != null) ? new DepartmentView(department.id(), department.code(), department.name())
					: null;
		}

		/** The person in an assignment, or {@code null} when only a department holds the asset. */
		Holder holder(AssetAssignment assignment) {
			if (assignment.getHolderMembershipId() != null) {
				MemberRef member = this.members.get(assignment.getHolderMembershipId());
				return new Holder(assignment.getHolderMembershipId(), (member != null) ? member.displayName() : null);
			}
			return (assignment.getHolderName() != null) ? new Holder(null, assignment.getHolderName()) : null;
		}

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

	/** The department that has an asset, as shown to people. */
	record DepartmentView(UUID id, String code, String name) {
	}

	/**
	 * The person who holds an asset.
	 *
	 * @param membershipId their membership; absent for someone who has no account
	 * @param name the member's name, or the name as it was typed
	 */
	record Holder(UUID membershipId, String name) {
	}

	/**
	 * One period during which an asset was held by someone.
	 *
	 * @param holder the person; absent when only a department has the asset
	 * @param department the department; absent when the asset was given to a person only
	 * @param endedOn the day the period ended; absent for whoever holds the asset now
	 */
	record AssignmentView(UUID id, Holder holder, DepartmentView department, LocalDate assignedOn, Person assignedBy,
			String note, LocalDate endedOn, Person endedBy) {

		private static AssignmentView of(AssetAssignment period, Names names) {
			return new AssignmentView(period.getId(), names.holder(period), names.department(period.getDepartmentId()),
					period.getAssignedOn(), names.person(period.getAssignedBy()), period.getNote(), period.getEndedOn(),
					names.person(period.getEndedBy()));
		}

	}

	/**
	 * An asset as shown to someone who may see the register.
	 *
	 * @param assetNumber what CivicDesk calls it, such as {@code AST-0042}
	 * @param inventoryNumber the number in the institution's own inventory book
	 * @param location where it is kept
	 * @param away where it is while it is not there: on its way, or at an outside place; absent
	 * when it is at its location
	 * @param assignment who holds it now; absent when nobody does
	 * @param purchaseCost what it cost, in rupees
	 * @param warrantyUntil the last day of its warranty
	 * @param warrantyState whether that day has passed, as of today
	 * @param withdrawnReason why the entry was made by mistake
	 * @param disposal how it left the institution; absent while it has not
	 */
	record AssetView(UUID id, String assetNumber, AssetStatus status, AssetCategory category, String description,
			String inventoryNumber, String serialNumber, AssetCondition condition, LocationView location, AssetAway away,
			AssignmentView assignment, LocalDate purchasedOn, String supplier, BigDecimal purchaseCost,
			String purchaseReference, LocalDate warrantyUntil, WarrantyState warrantyState, String notes,
			Person registeredBy, String withdrawnReason, AssetDisposal disposal, long version, Instant createdAt,
			Instant updatedAt) {
	}

	/**
	 * What someone is shown of a piece of equipment that they, or their department, hold: what
	 * it is and where, and nothing about what it cost or where it was bought.
	 *
	 * @param away where it is while it is not at its location; absent when it is there
	 * @param holder the person who holds it; absent when only the department does
	 * @param department the department that has it, if one does
	 * @param assignedOn the day it was given out
	 */
	record HeldAsset(UUID id, String assetNumber, AssetStatus status, AssetCategory category, String description,
			String inventoryNumber, String serialNumber, AssetCondition condition, LocationView location, AssetAway away,
			Holder holder, DepartmentView department, LocalDate assignedOn) {
	}

	/**
	 * One entry of an asset's history.
	 *
	 * @param note what changed, or the reason given; absent when the kind of entry says it all
	 */
	record HistoryEntry(UUID id, AssetActivityType type, Person actor, Instant occurredAt, String note) {
	}

}
