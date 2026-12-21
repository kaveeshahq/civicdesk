package com.civicdesk.problem;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.asset.AssetDirectory;
import com.civicdesk.asset.AssetRef;
import com.civicdesk.incident.IncidentDirectory;
import com.civicdesk.incident.IncidentRef;
import com.civicdesk.servicedesk.CaseDirectory;
import com.civicdesk.servicedesk.CaseRef;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * The problems of the current institution: writing them down, following them from "something
 * keeps going wrong" to "this is why" to "this was done about it", and gathering the incidents
 * and cases they are behind.
 *
 * <p>Who may call what is decided before these methods run, by the permissions on the
 * controller. Only those who see every incident and every case are let in, so incidents and
 * cases can be named to them freely.
 */
@Service
class ProblemService {

	static final Set<String> SORTABLE_FIELDS = Set.of("createdAt", "problemNumber");

	static final String TIMELINE_SORT_FIELD = "occurredAt";

	private final ProblemRepository problems;

	private final ProblemIncidentRepository incidentLinks;

	private final ProblemCaseRepository caseLinks;

	private final ProblemActionRepository actions;

	private final ProblemActivityRepository activities;

	private final ProblemNumbers numbers;

	private final MemberDirectory members;

	private final IncidentDirectory incidents;

	private final CaseDirectory cases;

	private final AssetDirectory assets;

	ProblemService(ProblemRepository problems, ProblemIncidentRepository incidentLinks,
			ProblemCaseRepository caseLinks, ProblemActionRepository actions, ProblemActivityRepository activities,
			ProblemNumbers numbers, MemberDirectory members, IncidentDirectory incidents, CaseDirectory cases,
			AssetDirectory assets) {
		this.problems = problems;
		this.incidentLinks = incidentLinks;
		this.caseLinks = caseLinks;
		this.actions = actions;
		this.activities = activities;
		this.numbers = numbers;
		this.members = members;
		this.incidents = incidents;
		this.cases = cases;
		this.assets = assets;
	}

	/**
	 * Writes down a new problem and gives it the next number. The incidents and cases that made
	 * someone notice it can be named straight away. Whoever writes it down is responsible for
	 * it until it is given to someone else.
	 */
	@Transactional
	ProblemView record(ProblemDetails details, List<UUID> incidentIds, List<UUID> caseIds, InstitutionAccess access) {
		if (details.assetId() != null) {
			this.assets.requireUsable(details.assetId(), access);
		}
		List<IncidentRef> behindIncidents = incidentIds.stream().map(this::requireIncident).toList();
		List<CaseRef> behindCases = caseIds.stream().map((caseId) -> requireCase(caseId, access)).toList();
		Problem problem = Problem.record(this.numbers.next(), details, access.membershipId());
		this.problems.saveAndFlush(problem);
		this.activities.save(ProblemActivity.recorded(problem.getId(), access.membershipId()));
		for (IncidentRef incident : behindIncidents) {
			this.incidentLinks.save(ProblemIncident.between(problem.getId(), incident.id(), access.membershipId()));
			note(problem, ProblemActivityType.INCIDENT_LINKED, access, described(incident));
		}
		for (CaseRef linked : behindCases) {
			this.caseLinks.save(ProblemCase.between(problem.getId(), linked.id(), access.membershipId()));
			note(problem, ProblemActivityType.CASE_LINKED, access, described(linked));
		}
		this.incidentLinks.flush();
		this.caseLinks.flush();
		return describe(problem);
	}

	@Transactional(readOnly = true)
	ProblemView get(UUID id) {
		return describe(load(id));
	}

	@Transactional(readOnly = true)
	Page<ProblemView> search(ProblemFilter filter, Pageable pageable) {
		for (Sort.Order order : pageable.getSort()) {
			if (!SORTABLE_FIELDS.contains(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. Sortable fields: " + String.join(", ", SORTABLE_FIELDS.stream().sorted().toList()) + ".");
			}
		}
		Page<Problem> page = this.problems.findAll(matching(filter), pageable);
		List<ProblemView> views = describe(page.getContent());
		return page.map((problem) -> views.get(page.getContent().indexOf(problem)));
	}

	/**
	 * The known issues: problems still being worked on that IT staff should recognise when new
	 * trouble comes in, each with what to do meanwhile. In the order they were written down.
	 */
	@Transactional(readOnly = true)
	List<KnownIssue> knownIssues() {
		List<Problem> found = this.problems
			.findByKnownIssueTrueAndStatusInOrderByCreatedAtAscIdAsc(ProblemStatus.current());
		Map<UUID, AssetRef> named = this.assets
			.findByIds(found.stream().map(Problem::getAssetId).filter(Objects::nonNull).distinct().toList());
		return found.stream()
			.map((problem) -> new KnownIssue(problem.getId(), problem.getProblemNumber(), problem.getStatus(),
					problem.getCategory(), problem.getTitle(), problem.getWorkaround(), problem.getRootCause(),
					(problem.getAssetId() != null) ? AssetLink.of(named.get(problem.getAssetId())) : null))
			.toList();
	}

	/**
	 * Corrects a problem, and writes what changed into its timeline. Sending the same details
	 * again changes nothing and records nothing.
	 * @param expectedVersion the version the caller last read
	 */
	@Transactional
	ProblemView changeDetails(UUID id, long expectedVersion, ProblemDetails details, InstitutionAccess access) {
		Problem problem = load(id);
		if (problem.getVersion() != expectedVersion) {
			throw new ConflictException("problem.stale-version",
					"The problem was changed after you loaded it. Reload it and apply your changes again.");
		}
		problem.requireOpen();
		// An asset that has left the register since may stay; only a newly chosen one is checked.
		if (details.assetId() != null && !details.assetId().equals(problem.getAssetId())) {
			this.assets.requireUsable(details.assetId(), access);
		}
		List<String> changes = problem.changeDetails(details, this::assetNumber);
		if (changes.isEmpty()) {
			return describe(problem);
		}
		this.problems.saveAndFlush(problem);
		note(problem, ProblemActivityType.DETAILS_CHANGED, access, String.join("; ", changes));
		return describe(problem);
	}

	/**
	 * Moves a problem to another stage.
	 * @param note what there is to say about the move
	 * @param rootCause what is behind it; needed to identify the cause
	 * @param resolution what was done about the cause; needed to resolve it
	 */
	@Transactional
	ProblemView moveTo(UUID id, ProblemStatus to, String note, String rootCause, String resolution,
			InstitutionAccess access) {
		Problem problem = load(id);
		long openActions = this.actions.countByProblemIdAndStatus(problem.getId(), ProblemActionStatus.OPEN);
		ProblemStatus from = problem.moveTo(to, note, rootCause, resolution, openActions);
		this.problems.saveAndFlush(problem);
		// The timeline says what the move itself said: the cause when it was found, what was done
		// when it was resolved, and otherwise the note.
		String said = switch (to) {
			case IDENTIFIED -> (from == ProblemStatus.RESOLVED) ? Problem.tidy(note) : problem.getRootCause();
			case RESOLVED -> problem.getResolution();
			default -> Problem.tidy(note);
		};
		this.activities.save(ProblemActivity.statusChanged(problem.getId(), access.membershipId(), from, to, said));
		return describe(problem);
	}

	/**
	 * Makes a member of IT staff responsible for the problem. Naming whoever already is
	 * changes nothing and records nothing.
	 */
	@Transactional
	ProblemView assign(UUID id, UUID membershipId, InstitutionAccess access) {
		Problem problem = load(id);
		problem.requireOpen();
		if (!membershipId.equals(problem.getAssignedTo())) {
			MemberRef assignee = this.members.find(membershipId)
				.orElseThrow(() -> new NotFoundException("membership.not-found",
						"No member has the id " + membershipId + "."));
			// A problem can only be given to someone who is working here now and may work on them.
			if (!assignee.active() || !assignee.may(Authorities.INSTITUTION_PROBLEM_MANAGE)) {
				throw new ConflictException("problem.assignee-not-eligible", assignee.displayName()
						+ " cannot be made responsible for problems. Choose an active member of IT staff.");
			}
			String before = this.members.find(problem.getAssignedTo())
				.map(MemberRef::displayName)
				.orElse("(unknown member)");
			problem.assignTo(membershipId);
			this.problems.saveAndFlush(problem);
			note(problem, ProblemActivityType.ASSIGNED, access, before + " → " + assignee.displayName());
		}
		return describe(problem);
	}

	/** Adds a note on how the work is going to the problem's timeline. The problem is not changed. */
	@Transactional
	TimelineEntry addUpdate(UUID id, String text, InstitutionAccess access) {
		Problem problem = load(id);
		problem.requireOpen();
		if (Problem.tidy(text) == null) {
			throw new IllegalArgumentException("An update must say something.");
		}
		ProblemActivity update = this.activities
			.saveAndFlush(ProblemActivity.of(problem.getId(), ProblemActivityType.UPDATE, access.membershipId(), text));
		return toEntry(update, this.members.findByIds(List.of(update.getActor())));
	}

	/**
	 * Marks a problem as entered by mistake. It stays on record with the reason. Actions that
	 * were still open are dropped: there is nothing left to do them for.
	 */
	@Transactional
	ProblemView withdraw(UUID id, String reason, InstitutionAccess access) {
		Problem problem = load(id);
		problem.withdraw(reason);
		this.problems.saveAndFlush(problem);
		Instant now = now();
		for (ProblemAction action : this.actions.findByProblemIdAndStatus(problem.getId(), ProblemActionStatus.OPEN)) {
			action.drop("The problem was withdrawn.", access.membershipId(), now);
			this.actions.save(action);
			note(problem, ProblemActivityType.ACTION_DROPPED, access,
					action.named() + ". Dropped: The problem was withdrawn.");
		}
		this.actions.flush();
		note(problem, ProblemActivityType.WITHDRAWN, access, problem.getWithdrawnReason());
		return describe(problem);
	}

	/** Everything that has happened to a problem, oldest first unless asked otherwise. */
	@Transactional(readOnly = true)
	Page<TimelineEntry> timeline(UUID id, Pageable pageable) {
		Problem problem = load(id);
		Sort.Direction direction = Sort.Direction.ASC;
		for (Sort.Order order : pageable.getSort()) {
			if (!TIMELINE_SORT_FIELD.equals(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. A timeline is sorted by " + TIMELINE_SORT_FIELD + " only.");
			}
			direction = order.getDirection();
		}
		// Entries written at the same instant keep the order they were written in.
		Page<ProblemActivity> page = this.activities.findByProblemId(problem.getId(), PageRequest
			.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(direction, TIMELINE_SORT_FIELD, "id")));
		Map<UUID, MemberRef> people = this.members
			.findByIds(page.getContent().stream().map(ProblemActivity::getActor).distinct().toList());
		return page.map((activity) -> toEntry(activity, people));
	}

	// --- the incidents and cases a problem is behind -----------------------------------------

	/**
	 * Says that the problem is behind an incident. An incident may have several problems
	 * behind it; linking it to a problem it is already on changes nothing.
	 */
	@Transactional
	ProblemView linkIncident(UUID id, UUID incidentId, InstitutionAccess access) {
		Problem problem = load(id);
		problem.requireOpen();
		IncidentRef incident = requireIncident(incidentId);
		if (this.incidentLinks.findByProblemIdAndIncidentIdAndRemovedAtIsNull(problem.getId(), incidentId).isEmpty()) {
			this.incidentLinks
				.saveAndFlush(ProblemIncident.between(problem.getId(), incidentId, access.membershipId()));
			note(problem, ProblemActivityType.INCIDENT_LINKED, access, described(incident));
		}
		return describe(problem);
	}

	/** Takes an incident off a problem again. */
	@Transactional
	ProblemView unlinkIncident(UUID id, UUID incidentId, InstitutionAccess access) {
		Problem problem = load(id);
		problem.requireOpen();
		ProblemIncident link = this.incidentLinks
			.findByProblemIdAndIncidentIdAndRemovedAtIsNull(problem.getId(), incidentId)
			.orElseThrow(() -> new NotFoundException("problem.incident-not-linked",
					"That incident is not linked to " + problem.getProblemNumber() + "."));
		link.remove(access.membershipId(), now());
		this.incidentLinks.saveAndFlush(link);
		note(problem, ProblemActivityType.INCIDENT_UNLINKED, access,
				this.incidents.find(incidentId).map(ProblemService::described).orElse(null));
		return describe(problem);
	}

	/** The incidents a problem is behind, in the order they were linked. */
	@Transactional(readOnly = true)
	List<LinkedIncident> incidentsOf(UUID id) {
		Problem problem = load(id);
		List<ProblemIncident> found = this.incidentLinks
			.findByProblemIdAndRemovedAtIsNullOrderByCreatedAtAscIdAsc(problem.getId());
		Map<UUID, IncidentRef> refs = this.incidents
			.findByIds(found.stream().map(ProblemIncident::getIncidentId).toList());
		return found.stream()
			.filter((link) -> refs.containsKey(link.getIncidentId()))
			.map((link) -> LinkedIncident.of(refs.get(link.getIncidentId()), link.getCreatedAt()))
			.toList();
	}

	/** Says that the problem is behind a case. Linking a case that is already on it changes nothing. */
	@Transactional
	ProblemView linkCase(UUID id, UUID caseId, InstitutionAccess access) {
		Problem problem = load(id);
		problem.requireOpen();
		CaseRef linked = requireCase(caseId, access);
		if (this.caseLinks.findByProblemIdAndCaseIdAndRemovedAtIsNull(problem.getId(), caseId).isEmpty()) {
			this.caseLinks.saveAndFlush(ProblemCase.between(problem.getId(), caseId, access.membershipId()));
			note(problem, ProblemActivityType.CASE_LINKED, access, described(linked));
		}
		return describe(problem);
	}

	/** Takes a case off a problem again. */
	@Transactional
	ProblemView unlinkCase(UUID id, UUID caseId, InstitutionAccess access) {
		Problem problem = load(id);
		problem.requireOpen();
		ProblemCase link = this.caseLinks.findByProblemIdAndCaseIdAndRemovedAtIsNull(problem.getId(), caseId)
			.orElseThrow(() -> new NotFoundException("problem.case-not-linked",
					"That case is not linked to " + problem.getProblemNumber() + "."));
		link.remove(access.membershipId(), now());
		this.caseLinks.saveAndFlush(link);
		CaseRef unlinked = this.cases.findByIds(List.of(caseId)).get(caseId);
		note(problem, ProblemActivityType.CASE_UNLINKED, access, (unlinked != null) ? described(unlinked) : null);
		return describe(problem);
	}

	/** The cases a problem is behind, in the order they were linked. */
	@Transactional(readOnly = true)
	List<LinkedCase> casesOf(UUID id) {
		Problem problem = load(id);
		List<ProblemCase> found = this.caseLinks.findByProblemIdAndRemovedAtIsNullOrderByCreatedAtAscIdAsc(problem.getId());
		Map<UUID, CaseRef> refs = this.cases.findByIds(found.stream().map(ProblemCase::getCaseId).toList());
		return found.stream()
			.filter((link) -> refs.containsKey(link.getCaseId()))
			.map((link) -> LinkedCase.of(refs.get(link.getCaseId()), link.getCreatedAt()))
			.toList();
	}

	private IncidentRef requireIncident(UUID incidentId) {
		IncidentRef incident = this.incidents.find(incidentId)
			.orElseThrow(() -> new NotFoundException("incident.not-found",
					"No incident has the id " + incidentId + "."));
		if (incident.withdrawn()) {
			throw new ConflictException("incident.withdrawn", incident.incidentNumber()
					+ " was withdrawn as entered by mistake, so no problem can be behind it.");
		}
		return incident;
	}

	private CaseRef requireCase(UUID caseId, InstitutionAccess access) {
		return this.cases.findVisibleTo(caseId, access)
			.orElseThrow(() -> new NotFoundException("case.not-found", "No case has the id " + caseId + "."));
	}

	// --- helpers ------------------------------------------------------------------------------

	private void note(Problem problem, ProblemActivityType type, InstitutionAccess access, String note) {
		this.activities.save(ProblemActivity.of(problem.getId(), type, access.membershipId(), note));
	}

	private Problem load(UUID id) {
		return this.problems.findById(id)
			.orElseThrow(() -> new NotFoundException("problem.not-found", "No problem has the id " + id + "."));
	}

	private static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}

	private static String described(IncidentRef incident) {
		return incident.incidentNumber() + ": " + incident.title();
	}

	private static String described(CaseRef linked) {
		return linked.caseNumber() + ": " + linked.title();
	}

	private String assetNumber(UUID assetId) {
		AssetRef asset = this.assets.findByIds(List.of(assetId)).get(assetId);
		return (asset != null) ? asset.assetNumber() : "(unknown asset)";
	}

	private static TimelineEntry toEntry(ProblemActivity activity, Map<UUID, MemberRef> people) {
		return new TimelineEntry(activity.getId(), activity.getType(), Person.of(people.get(activity.getActor())),
				activity.getOccurredAt(), activity.getFromStatus(), activity.getToStatus(), activity.getNote());
	}

	private ProblemView describe(Problem problem) {
		return describe(List.of(problem)).get(0);
	}

	/**
	 * Gathers what is needed to show problems: the people's names, the asset, and how many
	 * incidents, cases and open actions each has. Each is fetched once for the whole list.
	 */
	private List<ProblemView> describe(List<Problem> found) {
		if (found.isEmpty()) {
			return List.of();
		}
		List<UUID> ids = found.stream().map(Problem::getId).toList();
		Set<UUID> people = new HashSet<>();
		for (Problem problem : found) {
			people.add(problem.getAssignedTo());
			people.add(problem.getRecordedBy());
		}
		Map<UUID, MemberRef> names = this.members.findByIds(people);
		Map<UUID, AssetRef> named = this.assets
			.findByIds(found.stream().map(Problem::getAssetId).filter(Objects::nonNull).distinct().toList());
		Map<UUID, Long> incidentCounts = count(this.incidentLinks.findByProblemIdInAndRemovedAtIsNull(ids)
			.stream()
			.map(ProblemIncident::getProblemId)
			.toList());
		Map<UUID, Long> caseCounts = count(
				this.caseLinks.findByProblemIdInAndRemovedAtIsNull(ids).stream().map(ProblemCase::getProblemId).toList());
		Map<UUID, Long> openActions = count(this.actions.findByProblemIdInAndStatus(ids, ProblemActionStatus.OPEN)
			.stream()
			.map(ProblemAction::getProblemId)
			.toList());
		return found.stream()
			.map((problem) -> new ProblemView(problem.getId(), problem.getProblemNumber(), problem.getStatus(),
					problem.getCategory(), problem.getTitle(), problem.getDescription(), problem.getRootCause(),
					problem.getWorkaround(), problem.isKnownIssue(),
					(problem.getAssetId() != null) ? AssetLink.of(named.get(problem.getAssetId())) : null,
					Person.of(names.get(problem.getAssignedTo())), Person.of(names.get(problem.getRecordedBy())),
					problem.getResolution(), problem.getWithdrawnReason(),
					incidentCounts.getOrDefault(problem.getId(), 0L), caseCounts.getOrDefault(problem.getId(), 0L),
					openActions.getOrDefault(problem.getId(), 0L),
					problem.getStatus().next().stream().sorted().toList(), problem.getVersion(),
					problem.getCreatedAt(), problem.getUpdatedAt()))
			.toList();
	}

	private static Map<UUID, Long> count(Collection<UUID> problemIds) {
		return problemIds.stream().collect(Collectors.groupingBy((id) -> id, Collectors.counting()));
	}

	private static Specification<Problem> matching(ProblemFilter filter) {
		return (root, query, builder) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (filter.status() != null) {
				predicates.add(builder.equal(root.get("status"), filter.status()));
			}
			if (filter.open() != null) {
				Predicate current = root.get("status").in(ProblemStatus.current());
				predicates.add(filter.open() ? current : builder.not(current));
			}
			if (filter.category() != null) {
				predicates.add(builder.equal(root.get("category"), filter.category()));
			}
			if (filter.knownIssue() != null) {
				predicates.add(builder.equal(root.get("knownIssue"), filter.knownIssue()));
			}
			if (filter.assetId() != null) {
				predicates.add(builder.equal(root.get("assetId"), filter.assetId()));
			}
			if (filter.assignedTo() != null) {
				predicates.add(builder.equal(root.get("assignedTo"), filter.assignedTo()));
			}
			if (filter.incidentId() != null) {
				Subquery<UUID> behind = query.subquery(UUID.class);
				Root<ProblemIncident> link = behind.from(ProblemIncident.class);
				behind.select(link.get("problemId"))
					.where(builder.equal(link.get("incidentId"), filter.incidentId()),
							builder.isNull(link.get("removedAt")));
				predicates.add(root.get("id").in(behind));
			}
			if (filter.caseId() != null) {
				Subquery<UUID> behind = query.subquery(UUID.class);
				Root<ProblemCase> link = behind.from(ProblemCase.class);
				behind.select(link.get("problemId"))
					.where(builder.equal(link.get("caseId"), filter.caseId()), builder.isNull(link.get("removedAt")));
				predicates.add(root.get("id").in(behind));
			}
			if (StringUtils.hasText(filter.search())) {
				String pattern = "%" + escapeLike(filter.search().strip().toLowerCase(Locale.ROOT)) + "%";
				predicates.add(builder.or(builder.like(builder.lower(root.get("problemNumber")), pattern, '\\'),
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
	 * What to narrow the list of problems by. Every part is optional.
	 *
	 * @param open {@code true} for problems still being worked on, {@code false} for the others
	 * @param incidentId only problems that are behind this incident
	 * @param caseId only problems that are behind this case
	 * @param search text to find in the problem number or the title
	 */
	record ProblemFilter(ProblemStatus status, Boolean open, ProblemCategory category, Boolean knownIssue,
			UUID assetId, UUID assignedTo, UUID incidentId, UUID caseId, String search) {
	}

	/** A member, by name. */
	record Person(UUID membershipId, String displayName) {

		static Person of(MemberRef member) {
			return (member != null) ? new Person(member.membershipId(), member.displayName()) : null;
		}

	}

	/** An asset, as the register describes it now. */
	record AssetLink(UUID id, String assetNumber, String description) {

		static AssetLink of(AssetRef asset) {
			return (asset != null) ? new AssetLink(asset.id(), asset.assetNumber(), asset.description()) : null;
		}

	}

	/**
	 * An incident a problem is behind.
	 *
	 * @param status the stage the incident is at, by name
	 * @param linkedAt when it was linked to the problem
	 */
	record LinkedIncident(UUID id, String incidentNumber, String title, String status, Instant startedAt,
			Instant linkedAt) {

		static LinkedIncident of(IncidentRef ref, Instant linkedAt) {
			return new LinkedIncident(ref.id(), ref.incidentNumber(), ref.title(), ref.status(), ref.startedAt(),
					linkedAt);
		}

	}

	/**
	 * A case a problem is behind.
	 *
	 * @param status the stage the case is at, by name
	 * @param linkedAt when it was linked to the problem
	 */
	record LinkedCase(UUID id, String caseNumber, String title, String status, Instant linkedAt) {

		static LinkedCase of(CaseRef ref, Instant linkedAt) {
			return new LinkedCase(ref.id(), ref.caseNumber(), ref.title(), ref.status(), linkedAt);
		}

	}

	/**
	 * A problem as shown to those who work on problems.
	 *
	 * @param rootCause what is behind it; absent until the cause is identified
	 * @param workaround what to do meanwhile, if anything is known to help
	 * @param knownIssue whether IT staff should recognise it when new trouble comes in
	 * @param asset the asset the trouble keeps happening to, if it is about one
	 * @param resolution what was done about the cause; absent until it is resolved
	 * @param openActionCount how many actions are still to be done
	 * @param nextStatuses the stages it could be moved to from where it is
	 */
	record ProblemView(UUID id, String problemNumber, ProblemStatus status, ProblemCategory category, String title,
			String description, String rootCause, String workaround, boolean knownIssue, AssetLink asset,
			Person assignedTo, Person recordedBy, String resolution, String withdrawnReason, long incidentCount,
			long caseCount, long openActionCount, List<ProblemStatus> nextStatuses, long version, Instant createdAt,
			Instant updatedAt) {
	}

	/** A known issue: what it is, and what to do meanwhile. */
	record KnownIssue(UUID id, String problemNumber, ProblemStatus status, ProblemCategory category, String title,
			String workaround, String rootCause, AssetLink asset) {
	}

	/**
	 * One entry of a problem's timeline.
	 *
	 * @param fromStatus the stage before, for a move
	 * @param toStatus the stage after, for a move and for the first entry
	 * @param note what changed, what was said, or the reason given
	 */
	record TimelineEntry(UUID id, ProblemActivityType type, Person actor, Instant occurredAt,
			ProblemStatus fromStatus, ProblemStatus toStatus, String note) {
	}

}
