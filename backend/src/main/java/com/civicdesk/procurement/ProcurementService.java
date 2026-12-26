package com.civicdesk.procurement;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.asset.AssetDirectory;
import com.civicdesk.asset.AssetRef;
import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.organization.UnitRef;
import com.civicdesk.servicedesk.CaseDirectory;
import com.civicdesk.servicedesk.CaseProcurementEvent;
import com.civicdesk.servicedesk.CaseRef;
import com.civicdesk.servicedesk.CaseTimeline;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.ForbiddenException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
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
 * Use cases for the procurement requests of the current institution: writing them, changing
 * drafts, handing them in, sending them back, cancelling and closing them. Deciding them is
 * {@link ProcurementApprovalService}; ordering, receiving and what came of them is
 * {@link ProcurementPurchaseService}.
 *
 * <p>The controller lets in everyone who may have anything to do with requests. Which request
 * a member may see, and which they may work on, is decided here, by
 * {@link ProcurementVisibility}. A request the member may not see is reported exactly like one
 * that does not exist.
 */
@Service
class ProcurementService {

	static final Set<String> SORTABLE_FIELDS = Set.of("createdAt", "requestNumber", "neededBy");

	static final String TIMELINE_SORT_FIELD = "occurredAt";

	private final ProcurementRequestRepository requests;

	private final ProcurementItemRepository items;

	private final ProcurementQuotationRepository quotations;

	private final ProcurementHistory activities;

	private final ProcurementNumbers numbers;

	private final MemberDirectory members;

	private final OrganizationDirectory organization;

	private final CaseDirectory cases;

	private final CaseTimeline caseTimeline;

	private final AssetDirectory assets;

	private final ProcurementAssetRepository boughtAssets;

	private final ProcurementDecisions decisions;

	private final EntityManager entityManager;

	private final ZoneId timeZone;

	private final ProcurementNotices notices;

	/** @param timeZone decides which day it is, and so whether a day has passed */
	ProcurementService(ProcurementRequestRepository requests, ProcurementItemRepository items,
			ProcurementQuotationRepository quotations, ProcurementHistory activities,
			ProcurementNumbers numbers, MemberDirectory members, OrganizationDirectory organization,
			CaseDirectory cases, CaseTimeline caseTimeline, AssetDirectory assets,
			ProcurementAssetRepository boughtAssets, ProcurementDecisions decisions, ProcurementNotices notices,
			EntityManager entityManager, @Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.notices = notices;
		this.requests = requests;
		this.items = items;
		this.quotations = quotations;
		this.activities = activities;
		this.numbers = numbers;
		this.members = members;
		this.organization = organization;
		this.cases = cases;
		this.caseTimeline = caseTimeline;
		this.assets = assets;
		this.boughtAssets = boughtAssets;
		this.decisions = decisions;
		this.entityManager = entityManager;
		this.timeZone = ZoneId.of(timeZone);
	}

	/**
	 * Starts a new request as a draft and gives it the next number. Left out, the department is
	 * the one the writer is placed in. Only those who look after procurement may ask for a
	 * department other than their own.
	 */
	@Transactional
	RequestView draft(ProcurementDetails asked, List<ItemLine> lines, InstitutionAccess access) {
		ProcurementDetails details = new ProcurementDetails(asked.kind(), asked.title(), asked.justification(),
				chooseDepartment(asked.departmentId(), access), asked.neededBy(), asked.caseId(), asked.assetId());
		if (details.caseId() != null) {
			requireCase(details.caseId(), access);
		}
		if (details.assetId() != null) {
			this.assets.requireUsable(details.assetId(), access);
		}
		ProcurementRequest request = ProcurementRequest.draft(this.numbers.next(), details, access.membershipId(),
				today());
		this.requests.saveAndFlush(request);
		this.activities.save(ProcurementActivity.recorded(request.getId(), access.membershipId()));
		for (int i = 0; i < lines.size(); i++) {
			this.items.save(ProcurementItem.of(request.getId(), i + 1, lines.get(i)));
		}
		this.items.flush();
		return describe(request, access);
	}

	@Transactional(readOnly = true)
	RequestView get(UUID id, InstitutionAccess access) {
		return describe(loadVisible(id, access), access);
	}

	/** The requests the member may see, narrowed by what was asked for. */
	@Transactional(readOnly = true)
	Page<RequestView> search(RequestFilter filter, Pageable pageable, InstitutionAccess access) {
		for (Sort.Order order : pageable.getSort()) {
			if (!SORTABLE_FIELDS.contains(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. Sortable fields: " + String.join(", ", SORTABLE_FIELDS.stream().sorted().toList()) + ".");
			}
		}
		Page<ProcurementRequest> page = this.requests
			.findAll(ProcurementVisibility.visibleTo(access).and(matching(filter, access)), pageable);
		List<RequestView> views = describe(page.getContent(), access);
		return page.map((request) -> views.get(page.getContent().indexOf(request)));
	}

	/**
	 * Changes a draft, its items included, and writes what changed into its timeline. Sending
	 * the same again changes nothing and records nothing.
	 * @param expectedVersion the version the caller last read
	 * @param lines everything the request asks for now, in order
	 */
	@Transactional
	RequestView changeDetails(UUID id, long expectedVersion, ProcurementDetails asked, List<ItemLine> lines,
			InstitutionAccess access) {
		ProcurementRequest request = loadToWorkOn(id, access);
		if (request.getVersion() != expectedVersion) {
			throw new ConflictException("procurement.stale-version",
					"The request was changed after you loaded it. Reload it and apply your changes again.");
		}
		request.requireDraft();
		// What the request already points at may stay, even if it could not be chosen now; only
		// what is newly chosen is checked.
		UUID departmentId = (asked.departmentId() == null || asked.departmentId().equals(request.getDepartmentId()))
				? request.getDepartmentId() : chooseDepartment(asked.departmentId(), access);
		if (asked.caseId() != null && !asked.caseId().equals(request.getCaseId())) {
			requireCase(asked.caseId(), access);
		}
		if (asked.assetId() != null && !asked.assetId().equals(request.getAssetId())) {
			this.assets.requireUsable(asked.assetId(), access);
		}
		ProcurementDetails details = new ProcurementDetails(asked.kind(), asked.title(), asked.justification(),
				departmentId, asked.neededBy(), asked.caseId(), asked.assetId());
		List<String> changes = new ArrayList<>(request.changeDetails(details, today(),
				new ProcurementRequest.Names(this::departmentName, this::caseNumber, this::assetNumber)));
		boolean saidOfItself = !changes.isEmpty();
		String itemsChanged = replaceItems(request, lines, access);
		if (itemsChanged != null) {
			changes.add(itemsChanged);
		}
		if (changes.isEmpty()) {
			return describe(request, access);
		}
		if (saidOfItself) {
			this.requests.saveAndFlush(request);
		}
		else {
			// Only the items changed. They are part of what the request says, so its version moves
			// on all the same, and someone working from an older copy is told.
			this.items.flush();
			this.entityManager.lock(request, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
		}
		note(request, ProcurementActivityType.DETAILS_CHANGED, access, String.join("; ", changes));
		return describe(request, access);
	}

	/**
	 * Hands a request in, sends it back to be changed, cancels it or closes it. A case the
	 * request came from is told, from the moment the request is handed in.
	 *
	 * <p>Whoever wrote a request, and those who look after procurement, hand it in, take it back
	 * and cancel it. Whoever is to decide it may also send it back. Once it has its final
	 * approval there is an order to answer for, so only those who look after procurement cancel
	 * or close it.
	 * @param note what there is to say about the move; needed for everything but handing in
	 */
	@Transactional
	RequestView moveTo(UUID id, ProcurementStatus to, String note, InstitutionAccess access) {
		ProcurementRequest request = loadVisible(id, access);
		requireMayMove(request, to, access);
		List<ProcurementItem> asked = this.items
			.findByRequestIdAndRemovedAtIsNullOrderByLineNumberAsc(request.getId());
		ProcurementStatus from = request.moveTo(to, note, asked.size(), now());
		if (to == ProcurementStatus.SUBMITTED) {
			requireRecommendationExplained(request);
		}
		this.requests.saveAndFlush(request);
		String said = ProcurementRequest.tidy(note);
		this.activities
			.save(ProcurementActivity.statusChanged(request.getId(), access.membershipId(), from, to, said));
		switch (to) {
			case SUBMITTED -> {
				tellCase(request, CaseProcurementEvent.SUBMITTED, access,
						" (estimated " + Money.rupees(total(asked)) + ")");
				this.notices.handedIn(request, access);
			}
			case DRAFT -> {
				tellCase(request, CaseProcurementEvent.RETURNED, access, ". Sent back to be changed: " + said);
				this.notices.sentBack(request, said, access);
			}
			case CANCELLED -> {
				// A draft that is given up was never anybody else's business.
				if (from != ProcurementStatus.DRAFT) {
					tellCase(request, CaseProcurementEvent.CANCELLED, access, ". Cancelled: " + said);
				}
			}
			default -> {
			}
		}
		return describe(request, access);
	}

	private void requireMayMove(ProcurementRequest request, ProcurementStatus to, InstitutionAccess access) {
		boolean looksAfter = access.may(Authorities.INSTITUTION_PROCUREMENT_MANAGE);
		boolean allowed = switch (to) {
			case SUBMITTED -> ProcurementVisibility.canWorkOn(access, request);
			case DRAFT -> ProcurementVisibility.canWorkOn(access, request)
					|| this.decisions.readerFor(access).mayDecide(request);
			case CANCELLED -> request.getStatus().isApproved() ? looksAfter
					: ProcurementVisibility.canWorkOn(access, request);
			case CLOSED -> looksAfter;
			default -> throw new InvalidRequestException("procurement.status-has-own-request",
					"A request becomes " + to + " through a request of its own: approving, rejecting, ordering and"
							+ " receiving each say more than a note.");
		};
		if (!allowed) {
			throw new ForbiddenException("procurement.change-not-allowed",
					(request.getStatus().isApproved() || to == ProcurementStatus.CLOSED)
							? "Once " + request.getRequestNumber()
									+ " is approved, only those who look after procurement can cancel or close it."
							: "Only whoever wrote " + request.getRequestNumber()
									+ " and those who look after procurement can change it.");
		}
	}

	/**
	 * Notes on the timeline of the case a request came from what happened to the request. Does
	 * nothing for a request that came from no case.
	 * @param what what happened, as it follows the request's number and title
	 */
	void tellCase(ProcurementRequest request, CaseProcurementEvent event, InstitutionAccess access, String what) {
		if (request.getCaseId() != null) {
			this.caseTimeline.recordProcurement(request.getCaseId(), event, access.membershipId(),
					request.described() + what);
		}
	}

	/** Everything that has happened to a request, oldest first unless asked otherwise. */
	@Transactional(readOnly = true)
	Page<TimelineEntry> timeline(UUID id, Pageable pageable, InstitutionAccess access) {
		ProcurementRequest request = loadVisible(id, access);
		Sort.Direction direction = Sort.Direction.ASC;
		for (Sort.Order order : pageable.getSort()) {
			if (!TIMELINE_SORT_FIELD.equals(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. A timeline is sorted by " + TIMELINE_SORT_FIELD + " only.");
			}
			direction = order.getDirection();
		}
		// Entries written at the same instant keep the order they were written in.
		Page<ProcurementActivity> page = this.activities.findByRequestId(request.getId(), PageRequest
			.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(direction, TIMELINE_SORT_FIELD, "id")));
		Map<UUID, MemberRef> people = this.members
			.findByIds(page.getContent().stream().map(ProcurementActivity::getActor).distinct().toList());
		return page.map((activity) -> new TimelineEntry(activity.getId(), activity.getType(),
				Person.of(people.get(activity.getActor())), activity.getOccurredAt(), activity.getFromStatus(),
				activity.getToStatus(), activity.getNote()));
	}

	// --- for the other services of this module ----------------------------------------------

	/** The request, if the member may see it. Otherwise it is reported as not existing. */
	ProcurementRequest loadVisible(UUID id, InstitutionAccess access) {
		return this.requests.findById(id)
			.filter((request) -> ProcurementVisibility.canSee(access, request))
			.orElseThrow(() -> new NotFoundException("procurement.not-found",
					"No procurement request has the id " + id + "."));
	}

	/** The request, if the member may see it and may also change it. */
	ProcurementRequest loadToWorkOn(UUID id, InstitutionAccess access) {
		ProcurementRequest request = loadVisible(id, access);
		if (!ProcurementVisibility.canWorkOn(access, request)) {
			throw new ForbiddenException("procurement.change-not-allowed", "Only whoever wrote "
					+ request.getRequestNumber() + " and those who look after procurement can change it.");
		}
		return request;
	}

	void note(ProcurementRequest request, ProcurementActivityType type, InstitutionAccess access, String note) {
		this.activities.save(ProcurementActivity.of(request.getId(), type, access.membershipId(), note));
	}

	LocalDate today() {
		return LocalDate.now(this.timeZone);
	}

	static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}

	/** Whether no quotation that counts is cheaper than this one. Equal offers are all the cheapest. */
	static boolean isCheapest(ProcurementQuotation quotation, Collection<ProcurementQuotation> current) {
		return current.stream().noneMatch((other) -> other.getAmount().compareTo(quotation.getAmount()) < 0);
	}

	// --- helpers ----------------------------------------------------------------------------

	private UUID chooseDepartment(UUID asked, InstitutionAccess access) {
		UUID departmentId = (asked != null) ? asked : access.departmentId();
		if (departmentId == null) {
			throw new InvalidRequestException("procurement.department-required",
					"Say which department the request is for. You are not placed in one yourself.");
		}
		if (!access.may(Authorities.INSTITUTION_PROCUREMENT_MANAGE) && !departmentId.equals(access.departmentId())) {
			throw new ForbiddenException("procurement.department-not-allowed",
					"You can ask for the department you are placed in only.");
		}
		return this.organization.requireUsableDepartment(departmentId).id();
	}

	private CaseRef requireCase(UUID caseId, InstitutionAccess access) {
		return this.cases.findVisibleTo(caseId, access)
			.orElseThrow(() -> new NotFoundException("case.not-found", "No case has the id " + caseId + "."));
	}

	/**
	 * A request that is handed in recommending a quotation that is not the cheapest says why.
	 * The rule is checked when the quotation is recommended; this catches a cheaper one that
	 * was added afterwards.
	 */
	void requireRecommendationExplained(ProcurementRequest request) {
		List<ProcurementQuotation> current = this.quotations.findByRequestIdAndWithdrawnAtIsNull(request.getId());
		Optional<ProcurementQuotation> recommended = current.stream()
			.filter(ProcurementQuotation::isRecommended)
			.findFirst();
		if (recommended.isPresent() && recommended.get().getRecommendedReason() == null
				&& !isCheapest(recommended.get(), current)) {
			throw new ConflictException("procurement.recommendation-unexplained",
					request.getRequestNumber() + " recommends the quotation from " + recommended.get().getSupplier()
							+ ", which is no longer the cheapest. Recommend it again with the reason, or recommend another.");
		}
	}

	/**
	 * Makes the request ask for exactly these items. A line that stays in its place is changed
	 * in place; one that is no longer there is marked as removed.
	 * @return what to say about it in the timeline, or {@code null} if nothing changed
	 */
	private String replaceItems(ProcurementRequest request, List<ItemLine> lines, InstitutionAccess access) {
		List<ProcurementItem> current = this.items
			.findByRequestIdAndRemovedAtIsNullOrderByLineNumberAsc(request.getId());
		BigDecimal before = total(current);
		boolean changed = current.size() != lines.size();
		Instant now = now();
		for (int i = 0; i < Math.max(current.size(), lines.size()); i++) {
			if (i >= lines.size()) {
				current.get(i).remove(access.membershipId(), now);
			}
			else if (i >= current.size()) {
				this.items.save(ProcurementItem.of(request.getId(), i + 1, lines.get(i)));
			}
			else if (!current.get(i).says(lines.get(i))) {
				current.get(i).say(lines.get(i));
				changed = true;
			}
		}
		if (!changed) {
			return null;
		}
		this.items.flush();
		BigDecimal after = lines.stream().map(ItemLine::total).reduce(BigDecimal.ZERO, BigDecimal::add);
		return (before.compareTo(after) != 0)
				? "Items changed: estimated total " + Money.rupees(before) + " → " + Money.rupees(after)
				: "Items changed";
	}

	static BigDecimal total(Collection<ProcurementItem> lines) {
		return lines.stream().map(ProcurementItem::total).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2);
	}

	private String departmentName(UUID departmentId) {
		return this.organization.findDepartment(departmentId).map(UnitRef::name).orElse("(unknown department)");
	}

	private String caseNumber(UUID caseId) {
		CaseRef found = this.cases.findByIds(List.of(caseId)).get(caseId);
		return (found != null) ? found.caseNumber() : "(unknown case)";
	}

	private String assetNumber(UUID assetId) {
		AssetRef asset = this.assets.findByIds(List.of(assetId)).get(assetId);
		return (asset != null) ? asset.assetNumber() : "(unknown asset)";
	}

	RequestView describe(ProcurementRequest request, InstitutionAccess reader) {
		return describe(List.of(request), reader).get(0);
	}

	/**
	 * Gathers what is needed to show requests: the people's names, the department, case and
	 * asset, the items, the quotations and the assets that came of them. Each is fetched once
	 * for the whole list.
	 * @param reader who they are shown to, which decides whether they may decide them
	 */
	private List<RequestView> describe(List<ProcurementRequest> found, InstitutionAccess reader) {
		if (found.isEmpty()) {
			return List.of();
		}
		List<UUID> ids = found.stream().map(ProcurementRequest::getId).toList();
		Map<UUID, List<ProcurementAsset>> bought = this.boughtAssets
			.findByRequestIdInOrderByRegisteredAtAscIdAsc(ids)
			.stream()
			.collect(Collectors.groupingBy(ProcurementAsset::getRequestId));
		List<ProcurementAsset> allBought = bought.values().stream().flatMap(List::stream).toList();
		Map<UUID, MemberRef> names = this.members.findByIds(Stream
			.concat(found.stream()
				.flatMap((request) -> Stream.of(request.getRequestedBy(), request.getDepartmentApprovedBy(),
						request.getApprovedBy(), request.getRejectedBy())),
					allBought.stream().map(ProcurementAsset::getRegisteredBy))
			.filter(Objects::nonNull)
			.distinct()
			.toList());
		Map<UUID, UnitRef> departments = this.organization
			.findDepartments(found.stream().map(ProcurementRequest::getDepartmentId).distinct().toList());
		Map<UUID, CaseRef> linked = this.cases.findByIds(
				found.stream().map(ProcurementRequest::getCaseId).filter(Objects::nonNull).distinct().toList());
		Map<UUID, AssetRef> named = this.assets.findByIds(Stream
			.concat(found.stream().map(ProcurementRequest::getAssetId),
					allBought.stream().map(ProcurementAsset::getAssetId))
			.filter(Objects::nonNull)
			.distinct()
			.toList());
		Map<UUID, List<ProcurementItem>> lines = this.items
			.findByRequestIdInAndRemovedAtIsNullOrderByLineNumberAsc(ids)
			.stream()
			.collect(Collectors.groupingBy(ProcurementItem::getRequestId));
		Map<UUID, List<ProcurementQuotation>> offers = this.quotations.findByRequestIdInAndWithdrawnAtIsNull(ids)
			.stream()
			.collect(Collectors.groupingBy(ProcurementQuotation::getRequestId));
		ProcurementDecisions.Reader deciding = this.decisions.readerFor(reader);
		return found.stream().map((request) -> {
			List<ProcurementItem> asked = lines.getOrDefault(request.getId(), List.of());
			List<ProcurementQuotation> current = offers.getOrDefault(request.getId(), List.of());
			List<ProcurementAsset> arrived = bought.getOrDefault(request.getId(), List.of());
			Map<UUID, Integer> lineOf = asked.stream()
				.collect(Collectors.toMap(ProcurementItem::getId, ProcurementItem::getLineNumber));
			Recommendation recommendation = current.stream()
				.filter(ProcurementQuotation::isRecommended)
				.findFirst()
				.map((quotation) -> new Recommendation(quotation.getId(), quotation.getSupplier(),
						quotation.getAmount(), quotation.getRecommendedReason(), isCheapest(quotation, current)))
				.orElse(null);
			Approval approval = (request.getApprovedAt() == null) ? null
					: new Approval(Person.of(names.get(request.getApprovedBy())), request.getApprovedAt(),
							request.getApprovalNote(), request.getApprovedQuotationId(),
							current.stream()
								.filter((quotation) -> quotation.getId().equals(request.getApprovedQuotationId()))
								.map(ProcurementQuotation::getSupplier)
								.findFirst()
								.orElse(null),
							request.getApprovedAmount());
			return new RequestView(request.getId(), request.getRequestNumber(), request.getStatus(),
					request.getKind(), request.getTitle(), request.getJustification(),
					DepartmentLink.of(departments.get(request.getDepartmentId())), request.getNeededBy(),
					(request.getCaseId() != null) ? CaseLink.of(linked.get(request.getCaseId())) : null,
					(request.getAssetId() != null) ? AssetLink.of(named.get(request.getAssetId())) : null,
					Person.of(names.get(request.getRequestedBy())),
					asked.stream()
						.map((item) -> new ItemView(item.getLineNumber(), item.getDescription(), item.getQuantity(),
								item.getEstimatedUnitPrice(), item.total().setScale(2),
								arrived.stream().filter((asset) -> asset.getItemId().equals(item.getId())).count()))
						.toList(),
					total(asked), current.size(), recommendation, request.getSubmittedAt(),
					(request.getDepartmentApprovedAt() != null)
							? new Decision(Person.of(names.get(request.getDepartmentApprovedBy())),
									request.getDepartmentApprovedAt(), request.getDepartmentApprovalNote())
							: null,
					approval,
					(request.getRejectedAt() != null) ? new Decision(Person.of(names.get(request.getRejectedBy())),
							request.getRejectedAt(), request.getRejectedReason()) : null,
					(request.getOrderedOn() != null) ? new Order(request.getOrderReference(), request.getOrderedOn(),
							request.getExpectedOn()) : null,
					(request.getReceivedOn() != null)
							? new Receipt(request.getReceivedOn(), request.getReceiptReference()) : null,
					arrived.stream()
						.map((asset) -> RegisteredAsset.of(asset, lineOf.get(asset.getItemId()),
								named.get(asset.getAssetId()), names.get(asset.getRegisteredBy())))
						.toList(),
					request.getCancelledReason(), request.getClosingNote(),
					request.getStatus().next().stream().sorted().toList(), deciding.mayDecide(request),
					request.getVersion(), request.getCreatedAt(), request.getUpdatedAt());
		}).toList();
	}

	private static Specification<ProcurementRequest> matching(RequestFilter filter, InstitutionAccess access) {
		return (root, query, builder) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (filter.status() != null) {
				predicates.add(builder.equal(root.get("status"), filter.status()));
			}
			if (filter.open() != null) {
				Predicate open = root.get("status").in(ProcurementStatus.open());
				predicates.add(filter.open() ? open : builder.not(open));
			}
			if (filter.awaitingDecision() != null) {
				Predicate awaiting = root.get("status").in(ProcurementStatus.awaitingDecision());
				predicates.add(filter.awaitingDecision() ? awaiting : builder.not(awaiting));
			}
			if (filter.kind() != null) {
				predicates.add(builder.equal(root.get("kind"), filter.kind()));
			}
			if (filter.departmentId() != null) {
				predicates.add(builder.equal(root.get("departmentId"), filter.departmentId()));
			}
			if (filter.requestedBy() != null) {
				predicates.add(builder.equal(root.get("requestedBy"), filter.requestedBy()));
			}
			if (Boolean.TRUE.equals(filter.mine())) {
				predicates.add(builder.equal(root.get("requestedBy"), access.membershipId()));
			}
			if (filter.caseId() != null) {
				predicates.add(builder.equal(root.get("caseId"), filter.caseId()));
			}
			if (filter.assetId() != null) {
				predicates.add(builder.equal(root.get("assetId"), filter.assetId()));
			}
			if (StringUtils.hasText(filter.search())) {
				String pattern = "%" + escapeLike(filter.search().strip().toLowerCase(Locale.ROOT)) + "%";
				predicates.add(builder.or(builder.like(builder.lower(root.get("requestNumber")), pattern, '\\'),
						builder.like(builder.lower(root.get("title")), pattern, '\\')));
			}
			return builder.and(predicates.toArray(Predicate[]::new));
		};
	}

	/** Makes the characters that mean "anything" in a LIKE pattern match only themselves. */
	private static String escapeLike(String text) {
		return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	/**
	 * What to narrow the list of requests by. Every part is optional.
	 *
	 * @param open {@code true} for the requests there is still something to do about,
	 * {@code false} for those that are closed, rejected or cancelled
	 * @param awaitingDecision {@code true} for the requests waiting to be approved or rejected,
	 * by whomever; {@code false} for all others
	 * @param mine {@code true} for the requests the reader wrote themselves
	 * @param caseId only requests that came from this case
	 * @param assetId only requests about this asset
	 * @param search text to find in the request number or the title
	 */
	record RequestFilter(ProcurementStatus status, Boolean open, Boolean awaitingDecision, ProcurementKind kind,
			UUID departmentId, UUID requestedBy, Boolean mine, UUID caseId, UUID assetId, String search) {
	}

	/** A member, by name. */
	record Person(UUID membershipId, String displayName) {

		static Person of(MemberRef member) {
			return (member != null) ? new Person(member.membershipId(), member.displayName()) : null;
		}

	}

	/** A department, as it is called now. */
	record DepartmentLink(UUID id, String code, String name) {

		static DepartmentLink of(UnitRef unit) {
			return (unit != null) ? new DepartmentLink(unit.id(), unit.code(), unit.name()) : null;
		}

	}

	/**
	 * The case a request came from.
	 *
	 * @param status the stage the case is at, by name
	 */
	record CaseLink(UUID id, String caseNumber, String title, String status) {

		static CaseLink of(CaseRef ref) {
			return (ref != null) ? new CaseLink(ref.id(), ref.caseNumber(), ref.title(), ref.status()) : null;
		}

	}

	/** An asset, as the register describes it now. */
	record AssetLink(UUID id, String assetNumber, String description) {

		static AssetLink of(AssetRef asset) {
			return (asset != null) ? new AssetLink(asset.id(), asset.assetNumber(), asset.description()) : null;
		}

	}

	/**
	 * One line of what a request asks for.
	 *
	 * @param lineNumber where it stands on the request, from 1
	 * @param estimatedUnitPrice what one is thought to cost, in rupees
	 * @param estimatedTotal what the whole line is thought to cost
	 * @param registeredCount how many assets were entered in the register from this line
	 */
	record ItemView(int lineNumber, String description, int quantity, BigDecimal estimatedUnitPrice,
			BigDecimal estimatedTotal, long registeredCount) {
	}

	/**
	 * The quotation a request recommends.
	 *
	 * @param reason why this one; always given when it was not the cheapest at the time
	 * @param cheapest whether no other quotation of the request is cheaper now
	 */
	record Recommendation(UUID quotationId, String supplier, BigDecimal amount, String reason, boolean cheapest) {
	}

	/**
	 * What one of those who decide said of a request.
	 *
	 * @param note what they wrote; for a rejection, the reason
	 */
	record Decision(Person by, Instant at, String note) {
	}

	/**
	 * A request's final approval.
	 *
	 * @param quotationId the quotation it was given on
	 * @param supplier who that quotation is from
	 * @param amount what the quotation said when the approval was given, in rupees
	 */
	record Approval(Person by, Instant at, String note, UUID quotationId, String supplier, BigDecimal amount) {
	}

	/**
	 * The order placed for a request.
	 *
	 * @param reference the purchase order, as the institution numbers it
	 * @param expectedOn when the supplier is to deliver, if that was said
	 */
	record Order(String reference, LocalDate orderedOn, LocalDate expectedOn) {
	}

	/** @param reference the delivery note, invoice or goods received note, if there was one */
	record Receipt(LocalDate receivedOn, String reference) {
	}

	/**
	 * An asset that came of a request, as the register describes it now.
	 *
	 * @param lineNumber the line it was bought under
	 */
	record RegisteredAsset(Integer lineNumber, UUID id, String assetNumber, String description, Person registeredBy,
			Instant registeredAt) {

		static RegisteredAsset of(ProcurementAsset bought, Integer lineNumber, AssetRef asset, MemberRef by) {
			return new RegisteredAsset(lineNumber, bought.getAssetId(), (asset != null) ? asset.assetNumber() : null,
					(asset != null) ? asset.description() : null, Person.of(by), bought.getRegisteredAt());
		}

	}

	/**
	 * A request as shown to those who may see it.
	 *
	 * @param linkedCase the case it came from, if any
	 * @param asset the asset being repaired or replaced, if any
	 * @param estimatedTotal what everything it asks for is thought to cost, in rupees
	 * @param quotationCount how many quotations it has, not counting withdrawn ones
	 * @param recommendation the quotation it recommends, if any
	 * @param submittedAt when it was handed in; absent while it is a draft
	 * @param departmentApproval the first step, once the department it is for agreed
	 * @param approval the final step, once it was given
	 * @param rejection who refused it and why, if it was rejected
	 * @param registeredAssets what came of it, as far as it was entered in the asset register
	 * @param closingNote what was said when it was closed
	 * @param nextStatuses the stages it could be moved to from where it is
	 * @param canDecide whether whoever is reading may approve or reject it now
	 */
	record RequestView(UUID id, String requestNumber, ProcurementStatus status, ProcurementKind kind, String title,
			String justification, DepartmentLink department, LocalDate neededBy, CaseLink linkedCase,
			AssetLink asset, Person requestedBy, List<ItemView> items, BigDecimal estimatedTotal,
			long quotationCount, Recommendation recommendation, Instant submittedAt, Decision departmentApproval,
			Approval approval, Decision rejection, Order order, Receipt receipt,
			List<RegisteredAsset> registeredAssets, String cancelledReason, String closingNote,
			List<ProcurementStatus> nextStatuses, boolean canDecide, long version, Instant createdAt,
			Instant updatedAt) {
	}

	/**
	 * One entry of a request's timeline.
	 *
	 * @param fromStatus the stage before, for a move
	 * @param toStatus the stage after, for a move and for the first entry
	 * @param note what changed, what was said, or the reason given
	 */
	record TimelineEntry(UUID id, ProcurementActivityType type, Person actor, Instant occurredAt,
			ProcurementStatus fromStatus, ProcurementStatus toStatus, String note) {
	}

}
