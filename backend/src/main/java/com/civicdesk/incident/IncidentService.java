package com.civicdesk.incident;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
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
import com.civicdesk.notification.Notice;
import com.civicdesk.notification.NotificationKind;
import com.civicdesk.notification.NotificationSubject;
import com.civicdesk.notification.Notifier;
import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.organization.UnitRef;
import com.civicdesk.servicedesk.CaseDirectory;
import com.civicdesk.servicedesk.CaseIncidentEvent;
import com.civicdesk.servicedesk.CaseRef;
import com.civicdesk.servicedesk.CaseTimeline;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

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
 * The incidents of the current institution: writing them down, following them through their
 * stages, and gathering the cases that are part of them.
 *
 * <p>Who may call what is decided before these methods run, by the permissions on the
 * controllers. Everything a method does happens in one transaction, including what it tells
 * the timelines of cases, so an incident and its cases can never disagree.
 */
@Service
class IncidentService {

	static final Set<String> SORTABLE_FIELDS = Set.of("createdAt", "startedAt", "incidentNumber");

	static final String TIMELINE_SORT_FIELD = "occurredAt";

	/** How much of a long note the timeline of a case quotes. */
	private static final int QUOTED_LENGTH = 1000;

	private final IncidentRepository incidents;

	private final IncidentLocationRepository affected;

	private final IncidentCaseRepository links;

	private final IncidentActivityRepository activities;

	private final IncidentNumbers numbers;

	private final MemberDirectory members;

	private final OrganizationDirectory organization;

	private final CaseDirectory cases;

	private final CaseTimeline caseTimeline;

	private final AssetDirectory assets;

	private final EntityManager entityManager;

	private final ZoneId timeZone;

	/** @param timeZone the time zone times are told in when a change is described in words */
	private final Notifier notifier;

	IncidentService(IncidentRepository incidents, IncidentLocationRepository affected, IncidentCaseRepository links,
			IncidentActivityRepository activities, IncidentNumbers numbers, MemberDirectory members,
			OrganizationDirectory organization, CaseDirectory cases, CaseTimeline caseTimeline, AssetDirectory assets,
			Notifier notifier, EntityManager entityManager,
			@Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.notifier = notifier;
		this.incidents = incidents;
		this.affected = affected;
		this.links = links;
		this.activities = activities;
		this.numbers = numbers;
		this.members = members;
		this.organization = organization;
		this.cases = cases;
		this.caseTimeline = caseTimeline;
		this.assets = assets;
		this.entityManager = entityManager;
		this.timeZone = ZoneId.of(timeZone);
	}

	/**
	 * Writes down a new incident and gives it the next number. Whoever writes it down is
	 * responsible for it until it is given to someone else.
	 */
	@Transactional
	IncidentView record(IncidentDetails details, InstitutionAccess access) {
		for (UUID locationId : details.locationIds()) {
			this.organization.requireUsableLocation(locationId);
		}
		if (details.assetId() != null) {
			this.assets.requireUsable(details.assetId(), access);
		}
		Incident incident = Incident.record(this.numbers.next(), details, access.membershipId(), now());
		this.incidents.saveAndFlush(incident);
		for (UUID locationId : details.locationIds()) {
			this.affected.save(IncidentLocation.of(incident.getId(), locationId, access.membershipId()));
		}
		this.activities.save(IncidentActivity.recorded(incident.getId(), access.membershipId()));
		if (incident.isMajor()) {
			tellThoseInCharge(incident, NotificationKind.MAJOR_INCIDENT_DECLARED, "Major incident: "
					+ incident.getTitle() + ". Severity: " + incident.getSeverity().label() + ".", access);
		}
		return describe(incident);
	}

	@Transactional(readOnly = true)
	IncidentView get(UUID id) {
		return describe(load(id));
	}

	@Transactional(readOnly = true)
	Page<IncidentView> search(IncidentFilter filter, Pageable pageable) {
		for (Sort.Order order : pageable.getSort()) {
			if (!SORTABLE_FIELDS.contains(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. Sortable fields: " + String.join(", ", SORTABLE_FIELDS.stream().sorted().toList()) + ".");
			}
		}
		Page<Incident> page = this.incidents.findAll(matching(filter), pageable);
		List<IncidentView> views = describe(page.getContent());
		return page.map((incident) -> views.get(page.getContent().indexOf(incident)));
	}

	/**
	 * What is disrupted right now, for every member: the incidents that are not yet resolved,
	 * in short. Major ones first, then the most severe, then the most recent.
	 */
	@Transactional(readOnly = true)
	List<CurrentIncident> current() {
		List<Incident> found = new ArrayList<>(this.incidents.findByStatusIn(IncidentStatus.current()));
		found.sort(Comparator.comparing(Incident::isMajor)
			.thenComparing(Incident::getSeverity)
			.thenComparing(Incident::getStartedAt)
			.thenComparing(Incident::getId)
			.reversed());
		return inShort(found);
	}

	/**
	 * Corrects an incident, and writes what changed into its timeline. Sending the same details
	 * again changes nothing and records nothing.
	 * @param expectedVersion the version the caller last read
	 */
	@Transactional
	IncidentView changeDetails(UUID id, long expectedVersion, IncidentDetails details, InstitutionAccess access) {
		Incident incident = load(id);
		if (incident.getVersion() != expectedVersion) {
			throw new ConflictException("incident.stale-version",
					"The incident was changed after you loaded it. Reload it and apply your changes again.");
		}
		incident.requireOpen();
		List<IncidentLocation> current = this.affected.findByIncidentIdAndRemovedAtIsNull(incident.getId());
		Set<UUID> before = current.stream().map(IncidentLocation::getLocationId).collect(Collectors.toSet());
		List<UUID> added = details.locationIds().stream().filter((location) -> !before.contains(location)).toList();
		List<IncidentLocation> removed = current.stream()
			.filter((location) -> !details.locationIds().contains(location.getLocationId()))
			.toList();
		// A location or asset that has gone out of use since may stay; only a newly chosen one is
		// checked.
		for (UUID locationId : added) {
			this.organization.requireUsableLocation(locationId);
		}
		if (details.assetId() != null && !details.assetId().equals(incident.getAssetId())) {
			this.assets.requireUsable(details.assetId(), access);
		}
		Instant now = now();
		boolean wasMajor = incident.isMajor();
		List<String> changes = incident.changeDetails(details, this::assetNumber, this.timeZone, now);
		boolean saidOfItself = !changes.isEmpty();
		if (!added.isEmpty() || !removed.isEmpty()) {
			Map<UUID, UnitRef> names = this.organization.findLocations(Stream
				.concat(added.stream(), removed.stream().map(IncidentLocation::getLocationId))
				.toList());
			for (UUID locationId : added) {
				this.affected.save(IncidentLocation.of(incident.getId(), locationId, access.membershipId()));
			}
			for (IncidentLocation location : removed) {
				location.remove(access.membershipId(), now);
				this.affected.save(location);
			}
			List<String> moves = new ArrayList<>();
			if (!added.isEmpty()) {
				moves.add("added " + namesOf(added, names));
			}
			if (!removed.isEmpty()) {
				moves.add("removed " + namesOf(removed.stream().map(IncidentLocation::getLocationId).toList(), names));
			}
			changes.add("Affected locations: " + String.join("; ", moves));
		}
		if (changes.isEmpty()) {
			return describe(incident);
		}
		if (saidOfItself) {
			this.incidents.saveAndFlush(incident);
		}
		else {
			// Only the locations changed. They are part of what the incident says, so its version
			// moves on all the same, and someone working from an older copy is told.
			this.affected.flush();
			this.entityManager.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
		}
		record(incident, IncidentActivityType.DETAILS_CHANGED, access, String.join("; ", changes));
		if (!wasMajor && incident.isMajor()) {
			tellThoseInCharge(incident, NotificationKind.MAJOR_INCIDENT_DECLARED, "Now a major incident: "
					+ incident.getTitle() + ". Severity: " + incident.getSeverity().label() + ".", access);
		}
		return describe(incident);
	}

	/**
	 * A major incident is one those in charge must know of. Everyone who may see every incident
	 * is told: IT staff and the Institution Administrator.
	 */
	private void tellThoseInCharge(Incident incident, NotificationKind kind, String message,
			InstitutionAccess access) {
		this.notifier.tell(
				new Notice(kind, NotificationSubject.INCIDENT, incident.getId(), incident.getIncidentNumber(), message),
				this.members.findActiveHolding(Authorities.INSTITUTION_INCIDENT_VIEW)
					.stream()
					.map(MemberRef::membershipId)
					.toList(),
				access.membershipId());
	}

	/**
	 * Moves an incident to another stage, and tells the cases that are part of it when things
	 * work again or stop working again.
	 * @param note what there is to say about the move
	 * @param resolution what put it right; needed to resolve it
	 * @param restoredAt when things worked again, if not just now; used when mitigating or
	 * resolving
	 */
	@Transactional
	IncidentView moveTo(UUID id, IncidentStatus to, String note, String resolution, Instant restoredAt,
			InstitutionAccess access) {
		Incident incident = load(id);
		IncidentStatus from = incident.moveTo(to, note, resolution, restoredAt, now());
		this.incidents.saveAndFlush(incident);
		String said = (to == IncidentStatus.RESOLVED) ? incident.getResolution() : Incident.tidy(note);
		this.activities
			.save(IncidentActivity.statusChanged(incident.getId(), access.membershipId(), from, to, said));
		switch (to) {
			case MITIGATED -> tellCases(incident, CaseIncidentEvent.MITIGATED,
					"Things work again for now. " + quoted(said), access);
			case RESOLVED -> {
				tellCases(incident, CaseIncidentEvent.RESOLVED, "Resolved. " + quoted(said), access);
				if (incident.isMajor()) {
					tellThoseInCharge(incident, NotificationKind.MAJOR_INCIDENT_RESOLVED,
							"Major incident resolved: " + incident.getTitle() + ". " + quoted(said), access);
				}
			}
			case INVESTIGATING -> {
				if (from.isRestored()) {
					tellCases(incident, CaseIncidentEvent.REOPENED, "Being looked into again. " + quoted(said), access);
				}
			}
			default -> {
				// Closing an incident is paperwork; the people affected have nothing new to learn.
			}
		}
		return describe(incident);
	}

	/**
	 * Makes a member of IT staff responsible for the incident. Naming whoever already is
	 * changes nothing and records nothing.
	 */
	@Transactional
	IncidentView assign(UUID id, UUID membershipId, InstitutionAccess access) {
		Incident incident = load(id);
		incident.requireOpen();
		if (!membershipId.equals(incident.getAssignedTo())) {
			MemberRef assignee = this.members.find(membershipId)
				.orElseThrow(() -> new NotFoundException("membership.not-found",
						"No member has the id " + membershipId + "."));
			// An incident can only be given to someone who is working here now and may handle them.
			if (!assignee.active() || !assignee.may(Authorities.INSTITUTION_INCIDENT_MANAGE)) {
				throw new ConflictException("incident.assignee-not-eligible", assignee.displayName()
						+ " cannot be made responsible for incidents. Choose an active member of IT staff.");
			}
			String before = this.members.find(incident.getAssignedTo())
				.map(MemberRef::displayName)
				.orElse("(unknown member)");
			incident.assignTo(membershipId);
			this.incidents.saveAndFlush(incident);
			record(incident, IncidentActivityType.ASSIGNED, access, before + " → " + assignee.displayName());
		}
		return describe(incident);
	}

	/** Adds a progress update to the incident's timeline. The incident itself is not changed. */
	@Transactional
	TimelineEntry addUpdate(UUID id, String text, InstitutionAccess access) {
		Incident incident = load(id);
		incident.requireOpen();
		if (Incident.tidy(text) == null) {
			throw new IllegalArgumentException("An update must say something.");
		}
		IncidentActivity update = this.activities
			.saveAndFlush(IncidentActivity.of(incident.getId(), IncidentActivityType.UPDATE, access.membershipId(), text));
		return toEntry(update, this.members.findByIds(List.of(update.getActor())));
	}

	/**
	 * Marks an incident as entered by mistake. It stays on record with the reason. The cases
	 * that were part of it are let go, so they can be made part of the right one.
	 */
	@Transactional
	IncidentView withdraw(UUID id, String reason, InstitutionAccess access) {
		Incident incident = load(id);
		incident.withdraw(reason);
		this.incidents.saveAndFlush(incident);
		Instant now = now();
		for (IncidentCase link : this.links.findByIncidentIdAndRemovedAtIsNullOrderByCreatedAtAscIdAsc(incident.getId())) {
			link.remove(access.membershipId(), now);
			this.links.save(link);
			this.caseTimeline.recordIncident(link.getCaseId(), CaseIncidentEvent.WITHDRAWN, access.membershipId(),
					incident.described() + ". The incident was entered by mistake; this case is no longer part of it.");
		}
		this.links.flush();
		record(incident, IncidentActivityType.WITHDRAWN, access, incident.getWithdrawnReason());
		return describe(incident);
	}

	/** Everything that has happened to an incident, oldest first unless asked otherwise. */
	@Transactional(readOnly = true)
	Page<TimelineEntry> timeline(UUID id, Pageable pageable) {
		Incident incident = load(id);
		Sort.Direction direction = Sort.Direction.ASC;
		for (Sort.Order order : pageable.getSort()) {
			if (!TIMELINE_SORT_FIELD.equals(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. A timeline is sorted by " + TIMELINE_SORT_FIELD + " only.");
			}
			direction = order.getDirection();
		}
		// Entries written at the same instant keep the order they were written in.
		Page<IncidentActivity> page = this.activities.findByIncidentId(incident.getId(), PageRequest
			.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(direction, TIMELINE_SORT_FIELD, "id")));
		Map<UUID, MemberRef> people = this.members
			.findByIds(page.getContent().stream().map(IncidentActivity::getActor).distinct().toList());
		return page.map((activity) -> toEntry(activity, people));
	}

	// --- the cases that are part of an incident ----------------------------------------------

	/**
	 * Makes a case part of an incident, and notes it on both timelines. The case must be one
	 * the caller may see. A case is part of at most one incident; linking it to the incident it
	 * already belongs to changes nothing.
	 */
	@Transactional
	IncidentView linkCase(UUID id, UUID caseId, InstitutionAccess access) {
		Incident incident = load(id);
		incident.requireOpen();
		CaseRef linked = requireVisibleCase(caseId, access);
		Optional<IncidentCase> existing = this.links.findByCaseIdAndRemovedAtIsNull(caseId);
		if (existing.isPresent()) {
			if (existing.get().getIncidentId().equals(incident.getId())) {
				return describe(incident);
			}
			String other = this.incidents.findById(existing.get().getIncidentId())
				.map(Incident::getIncidentNumber)
				.orElse("another incident");
			throw new ConflictException("incident.case-already-linked", linked.caseNumber() + " is already part of "
					+ other + ". A case is part of one incident at a time; take it off that one first.");
		}
		this.links.saveAndFlush(IncidentCase.between(incident.getId(), caseId, access.membershipId()));
		record(incident, IncidentActivityType.CASE_LINKED, access, linked.caseNumber() + ": " + linked.title());
		this.caseTimeline.recordIncident(caseId, CaseIncidentEvent.LINKED, access.membershipId(),
				incident.described());
		return describe(incident);
	}

	/** Takes a case off an incident again, and notes it on both timelines. */
	@Transactional
	IncidentView unlinkCase(UUID id, UUID caseId, InstitutionAccess access) {
		Incident incident = load(id);
		incident.requireOpen();
		IncidentCase link = this.links.findByCaseIdAndRemovedAtIsNull(caseId)
			.filter((found) -> found.getIncidentId().equals(incident.getId()))
			.orElseThrow(() -> new NotFoundException("incident.case-not-linked",
					"That case is not part of " + incident.getIncidentNumber() + "."));
		link.remove(access.membershipId(), now());
		this.links.saveAndFlush(link);
		CaseRef unlinked = this.cases.findByIds(List.of(caseId)).get(caseId);
		record(incident, IncidentActivityType.CASE_UNLINKED, access,
				(unlinked != null) ? unlinked.caseNumber() + ": " + unlinked.title() : null);
		this.caseTimeline.recordIncident(caseId, CaseIncidentEvent.UNLINKED, access.membershipId(),
				incident.described());
		return describe(incident);
	}

	/** The cases that are part of an incident, in the order they were made part of it. */
	@Transactional(readOnly = true)
	List<LinkedCase> casesOf(UUID id) {
		Incident incident = load(id);
		List<IncidentCase> found = this.links.findByIncidentIdAndRemovedAtIsNullOrderByCreatedAtAscIdAsc(incident.getId());
		// Whoever may see incidents in full also sees every case, so the cases can be named to them.
		Map<UUID, CaseRef> refs = this.cases.findByIds(found.stream().map(IncidentCase::getCaseId).toList());
		return found.stream()
			.filter((link) -> refs.containsKey(link.getCaseId()))
			.map((link) -> LinkedCase.of(refs.get(link.getCaseId()), link.getCreatedAt()))
			.toList();
	}

	/**
	 * The incident a case is part of, in short, for the people who follow that case. Someone
	 * who may not see the case is told it does not exist.
	 * @return empty if the case is part of no incident
	 */
	@Transactional(readOnly = true)
	Optional<CurrentIncident> incidentOfCase(UUID caseId, InstitutionAccess access) {
		requireVisibleCase(caseId, access);
		return this.links.findByCaseIdAndRemovedAtIsNull(caseId)
			.flatMap((link) -> this.incidents.findById(link.getIncidentId()))
			.map((incident) -> inShort(List.of(incident)).get(0));
	}

	private void tellCases(Incident incident, CaseIncidentEvent event, String whatHappened, InstitutionAccess access) {
		for (IncidentCase link : this.links.findByIncidentIdAndRemovedAtIsNullOrderByCreatedAtAscIdAsc(incident.getId())) {
			this.caseTimeline.recordIncident(link.getCaseId(), event, access.membershipId(),
					incident.described() + ". " + whatHappened.strip());
		}
	}

	private CaseRef requireVisibleCase(UUID caseId, InstitutionAccess access) {
		return this.cases.findVisibleTo(caseId, access)
			.orElseThrow(() -> new NotFoundException("case.not-found", "No case has the id " + caseId + "."));
	}

	// --- helpers ------------------------------------------------------------------------------

	private void record(Incident incident, IncidentActivityType type, InstitutionAccess access, String note) {
		this.activities.save(IncidentActivity.of(incident.getId(), type, access.membershipId(), note));
	}

	private Incident load(UUID id) {
		return this.incidents.findById(id)
			.orElseThrow(() -> new NotFoundException("incident.not-found", "No incident has the id " + id + "."));
	}

	private static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}

	private String assetNumber(UUID assetId) {
		AssetRef asset = this.assets.findByIds(List.of(assetId)).get(assetId);
		return (asset != null) ? asset.assetNumber() : "(unknown asset)";
	}

	private static String namesOf(Collection<UUID> locationIds, Map<UUID, UnitRef> names) {
		return locationIds.stream()
			.map((id) -> names.containsKey(id) ? names.get(id).name() : "(unknown location)")
			.sorted()
			.collect(Collectors.joining(", "));
	}

	/** A long note, cut short for the timeline of a case; the incident has all of it. */
	private static String quoted(String text) {
		if (text == null) {
			return "";
		}
		return (text.length() <= QUOTED_LENGTH) ? text : text.substring(0, QUOTED_LENGTH - 1).stripTrailing() + "…";
	}

	private static TimelineEntry toEntry(IncidentActivity activity, Map<UUID, MemberRef> people) {
		return new TimelineEntry(activity.getId(), activity.getType(), Person.of(people.get(activity.getActor())),
				activity.getOccurredAt(), activity.getFromStatus(), activity.getToStatus(), activity.getNote());
	}

	private IncidentView describe(Incident incident) {
		return describe(List.of(incident)).get(0);
	}

	/**
	 * Gathers what is needed to show incidents: the people's names, the locations affected, the
	 * asset at fault and how many cases are part of each. Each is fetched once for the whole
	 * list.
	 */
	private List<IncidentView> describe(List<Incident> found) {
		if (found.isEmpty()) {
			return List.of();
		}
		List<UUID> ids = found.stream().map(Incident::getId).toList();
		Set<UUID> people = new HashSet<>();
		for (Incident incident : found) {
			people.add(incident.getAssignedTo());
			people.add(incident.getRecordedBy());
		}
		Map<UUID, MemberRef> names = this.members.findByIds(people);
		Map<UUID, List<LocationView>> locations = locationsOf(ids);
		Map<UUID, AssetRef> named = this.assets
			.findByIds(found.stream().map(Incident::getAssetId).filter(Objects::nonNull).distinct().toList());
		Map<UUID, Long> caseCounts = this.links.findByIncidentIdInAndRemovedAtIsNull(ids)
			.stream()
			.collect(Collectors.groupingBy(IncidentCase::getIncidentId, Collectors.counting()));
		return found.stream()
			.map((incident) -> new IncidentView(incident.getId(), incident.getIncidentNumber(), incident.getStatus(),
					incident.getCategory(), incident.getSeverity(), incident.isMajor(), incident.getTitle(),
					incident.getDescription(), incident.getStartedAt(), incident.getRestoredAt(),
					minutes(incident.downtime()), locations.getOrDefault(incident.getId(), List.of()),
					(incident.getAssetId() != null) ? AssetLink.of(named.get(incident.getAssetId())) : null,
					Person.of(names.get(incident.getAssignedTo())), Person.of(names.get(incident.getRecordedBy())),
					incident.getResolution(), incident.getWithdrawnReason(),
					caseCounts.getOrDefault(incident.getId(), 0L),
					incident.getStatus().next().stream().sorted().toList(), incident.getVersion(),
					incident.getCreatedAt(), incident.getUpdatedAt()))
			.toList();
	}

	private List<CurrentIncident> inShort(List<Incident> found) {
		if (found.isEmpty()) {
			return List.of();
		}
		Map<UUID, List<LocationView>> locations = locationsOf(found.stream().map(Incident::getId).toList());
		return found.stream()
			.map((incident) -> new CurrentIncident(incident.getId(), incident.getIncidentNumber(),
					incident.getStatus(), incident.getCategory(), incident.getSeverity(), incident.isMajor(),
					incident.getTitle(), incident.getStartedAt(), incident.getRestoredAt(),
					locations.getOrDefault(incident.getId(), List.of())))
			.toList();
	}

	/** The locations each incident affects, by name. */
	private Map<UUID, List<LocationView>> locationsOf(List<UUID> incidentIds) {
		List<IncidentLocation> found = this.affected.findByIncidentIdInAndRemovedAtIsNull(incidentIds);
		Map<UUID, UnitRef> units = this.organization
			.findLocations(found.stream().map(IncidentLocation::getLocationId).distinct().toList());
		return found.stream()
			.filter((location) -> units.containsKey(location.getLocationId()))
			.collect(Collectors.groupingBy(IncidentLocation::getIncidentId,
					Collectors.collectingAndThen(Collectors.toList(),
							(list) -> list.stream()
								.map((location) -> LocationView.of(units.get(location.getLocationId())))
								.sorted(Comparator.comparing(LocationView::name).thenComparing(LocationView::id))
								.toList())));
	}

	private static Long minutes(Duration downtime) {
		return (downtime != null) ? downtime.toMinutes() : null;
	}

	private static Specification<Incident> matching(IncidentFilter filter) {
		return (root, query, builder) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (filter.status() != null) {
				predicates.add(builder.equal(root.get("status"), filter.status()));
			}
			if (filter.open() != null) {
				Predicate current = root.get("status").in(IncidentStatus.current());
				predicates.add(filter.open() ? current : builder.not(current));
			}
			if (filter.category() != null) {
				predicates.add(builder.equal(root.get("category"), filter.category()));
			}
			if (filter.severity() != null) {
				predicates.add(builder.equal(root.get("severity"), filter.severity()));
			}
			if (filter.major() != null) {
				predicates.add(builder.equal(root.get("major"), filter.major()));
			}
			if (filter.assetId() != null) {
				predicates.add(builder.equal(root.get("assetId"), filter.assetId()));
			}
			if (filter.assignedTo() != null) {
				predicates.add(builder.equal(root.get("assignedTo"), filter.assignedTo()));
			}
			if (filter.locationId() != null) {
				Subquery<UUID> affecting = query.subquery(UUID.class);
				Root<IncidentLocation> location = affecting.from(IncidentLocation.class);
				affecting.select(location.get("incidentId"))
					.where(builder.equal(location.get("locationId"), filter.locationId()),
							builder.isNull(location.get("removedAt")));
				predicates.add(root.get("id").in(affecting));
			}
			if (StringUtils.hasText(filter.search())) {
				String pattern = "%" + escapeLike(filter.search().strip().toLowerCase(Locale.ROOT)) + "%";
				predicates.add(builder.or(builder.like(builder.lower(root.get("incidentNumber")), pattern, '\\'),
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
	 * What to narrow the list of incidents by. Every part is optional.
	 *
	 * @param open {@code true} for incidents not yet resolved, {@code false} for the others
	 * @param locationId only incidents that affect this location
	 * @param assetId only incidents this asset was at fault in
	 * @param assignedTo only incidents this member is responsible for
	 * @param search text to find in the incident number or the title
	 */
	record IncidentFilter(IncidentStatus status, Boolean open, IncidentCategory category, IncidentSeverity severity,
			Boolean major, UUID locationId, UUID assetId, UUID assignedTo, String search) {
	}

	/** A member, by name. */
	record Person(UUID membershipId, String displayName) {

		static Person of(MemberRef member) {
			return (member != null) ? new Person(member.membershipId(), member.displayName()) : null;
		}

	}

	/** A location an incident affects. */
	record LocationView(UUID id, String code, String name) {

		static LocationView of(UnitRef unit) {
			return new LocationView(unit.id(), unit.code(), unit.name());
		}

	}

	/** The asset at fault, as the register describes it now. */
	record AssetLink(UUID id, String assetNumber, String description) {

		static AssetLink of(AssetRef asset) {
			return (asset != null) ? new AssetLink(asset.id(), asset.assetNumber(), asset.description()) : null;
		}

	}

	/**
	 * A case that is part of an incident.
	 *
	 * @param status the stage the case is at, by name
	 * @param linkedAt when it was made part of the incident
	 */
	record LinkedCase(UUID id, String caseNumber, String title, String status, Instant linkedAt) {

		static LinkedCase of(CaseRef ref, Instant linkedAt) {
			return new LinkedCase(ref.id(), ref.caseNumber(), ref.title(), ref.status(), linkedAt);
		}

	}

	/**
	 * An incident as shown to those who handle incidents.
	 *
	 * @param restoredAt when things worked again; absent while they do not
	 * @param downtimeMinutes how long things did not work, once they work again
	 * @param locations the locations it affects, by name; empty when it is tied to none
	 * @param asset the asset at fault, if one is known
	 * @param caseCount how many cases are part of it
	 * @param nextStatuses the stages it could be moved to from where it is
	 */
	record IncidentView(UUID id, String incidentNumber, IncidentStatus status, IncidentCategory category,
			IncidentSeverity severity, boolean major, String title, String description, Instant startedAt,
			Instant restoredAt, Long downtimeMinutes, List<LocationView> locations, AssetLink asset, Person assignedTo,
			Person recordedBy, String resolution, String withdrawnReason, long caseCount,
			List<IncidentStatus> nextStatuses, long version, Instant createdAt, Instant updatedAt) {
	}

	/**
	 * An incident in short, for everyone: enough to know that something is down, where, and
	 * since when. It says nothing of the description, the timeline, the cases or who is
	 * responsible.
	 */
	record CurrentIncident(UUID id, String incidentNumber, IncidentStatus status, IncidentCategory category,
			IncidentSeverity severity, boolean major, String title, Instant startedAt, Instant restoredAt,
			List<LocationView> locations) {
	}

	/**
	 * One entry of an incident's timeline.
	 *
	 * @param fromStatus the stage before, for a move
	 * @param toStatus the stage after, for a move and for the first entry
	 * @param note what changed, what was said, or the reason given
	 */
	record TimelineEntry(UUID id, IncidentActivityType type, Person actor, Instant occurredAt,
			IncidentStatus fromStatus, IncidentStatus toStatus, String note) {
	}

}
