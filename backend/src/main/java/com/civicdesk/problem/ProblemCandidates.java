package com.civicdesk.problem;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.civicdesk.asset.AssetDirectory;
import com.civicdesk.asset.AssetRef;
import com.civicdesk.incident.IncidentDirectory;
import com.civicdesk.incident.IncidentRef;
import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.organization.UnitRef;
import com.civicdesk.problem.ProblemActionService.ProblemSummary;
import com.civicdesk.problem.ProblemService.AssetLink;
import com.civicdesk.servicedesk.CaseDirectory;
import com.civicdesk.servicedesk.CaseRef;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Points out where trouble repeats, so that someone can ask why: assets that case after case
 * is reported about, and locations where the same kind of incident keeps happening.
 *
 * <p>Nothing is stored. The answer is worked out from the cases and incidents each time, so it
 * is never out of date, and a case that was cancelled or an incident that was withdrawn stops
 * counting at once.
 */
@Service
class ProblemCandidates {

	private final CaseDirectory cases;

	private final IncidentDirectory incidents;

	private final AssetDirectory assets;

	private final OrganizationDirectory organization;

	private final ProblemRepository problems;

	private final ProblemIncidentRepository incidentLinks;

	private final ProblemCaseRepository caseLinks;

	private final int threshold;

	private final int months;

	private final ZoneId timeZone;

	/**
	 * @param threshold how many times something has to happen to count as repeating
	 * @param months how far back to look
	 */
	ProblemCandidates(CaseDirectory cases, IncidentDirectory incidents, AssetDirectory assets,
			OrganizationDirectory organization, ProblemRepository problems, ProblemIncidentRepository incidentLinks,
			ProblemCaseRepository caseLinks, @Value("${civicdesk.problem.repeat-threshold:3}") int threshold,
			@Value("${civicdesk.problem.repeat-months:6}") int months,
			@Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		if (threshold < 2 || months < 1) {
			throw new IllegalArgumentException("Repeat trouble means at least twice, within at least a month.");
		}
		this.cases = cases;
		this.incidents = incidents;
		this.assets = assets;
		this.organization = organization;
		this.problems = problems;
		this.incidentLinks = incidentLinks;
		this.caseLinks = caseLinks;
		this.threshold = threshold;
		this.months = months;
		this.timeZone = ZoneId.of(timeZone);
	}

	@Transactional(readOnly = true)
	Candidates find() {
		LocalDate from = LocalDate.now(this.timeZone).minusMonths(this.months);
		Instant since = from.atStartOfDay(this.timeZone).toInstant();

		Map<UUID, List<CaseRef>> casesByAsset = new LinkedHashMap<>();
		this.cases.findNamingAssetsSince(since).forEach((assetId, named) -> {
			if (named.size() >= this.threshold) {
				casesByAsset.put(assetId, named);
			}
		});
		List<Repeated> repeated = new ArrayList<>();
		this.incidents.findByAffectedLocationSince(since)
			.forEach((locationId, affecting) -> affecting.stream()
				.collect(Collectors.groupingBy(IncidentRef::category, LinkedHashMap::new, Collectors.toList()))
				.forEach((category, same) -> {
					if (same.size() >= this.threshold) {
						repeated.add(new Repeated(locationId, category, same));
					}
				}));

		Covered covered = covered(casesByAsset, repeated);
		Map<UUID, AssetRef> named = this.assets.findByIds(casesByAsset.keySet());
		Map<UUID, UnitRef> places = this.organization
			.findLocations(repeated.stream().map(Repeated::locationId).distinct().toList());

		List<AssetCandidate> byAsset = casesByAsset.entrySet()
			.stream()
			.filter((entry) -> named.containsKey(entry.getKey()))
			.map((entry) -> new AssetCandidate(AssetLink.of(named.get(entry.getKey())), entry.getValue().size(),
					entry.getValue().stream().map(CaseSummary::of).toList(),
					covered.of(covered.byAsset.get(entry.getKey()),
							entry.getValue().stream().map(CaseRef::id).map(covered.byCase::get).toList())))
			.sorted(Comparator.comparing(AssetCandidate::caseCount)
				.reversed()
				.thenComparing((candidate) -> candidate.asset().assetNumber()))
			.toList();
		List<IncidentCandidate> byLocation = repeated.stream()
			.filter((found) -> places.containsKey(found.locationId()))
			.map((found) -> new IncidentCandidate(found.category(), LocationView.of(places.get(found.locationId())),
					found.incidents().size(), found.incidents().stream().map(IncidentSummary::of).toList(),
					covered.of(null, found.incidents().stream().map(IncidentRef::id).map(covered.byIncident::get).toList())))
			.sorted(Comparator.comparing(IncidentCandidate::incidentCount)
				.reversed()
				.thenComparing((candidate) -> candidate.location().name())
				.thenComparing(IncidentCandidate::category))
			.toList();
		return new Candidates(from, this.threshold, byAsset, byLocation);
	}

	/**
	 * Finds the problems that already look at what repeats: those linked to one of the cases
	 * or incidents, and those about one of the assets. Withdrawn problems do not count.
	 */
	private Covered covered(Map<UUID, List<CaseRef>> casesByAsset, List<Repeated> repeated) {
		List<UUID> caseIds = casesByAsset.values().stream().flatMap(List::stream).map(CaseRef::id).toList();
		List<UUID> incidentIds = repeated.stream()
			.flatMap((found) -> found.incidents().stream())
			.map(IncidentRef::id)
			.distinct()
			.toList();
		Map<UUID, Set<UUID>> byCase = new LinkedHashMap<>();
		if (!caseIds.isEmpty()) {
			this.caseLinks.findByCaseIdInAndRemovedAtIsNull(caseIds)
				.forEach((link) -> byCase.computeIfAbsent(link.getCaseId(), (id) -> new HashSet<>())
					.add(link.getProblemId()));
		}
		Map<UUID, Set<UUID>> byIncident = new LinkedHashMap<>();
		if (!incidentIds.isEmpty()) {
			this.incidentLinks.findByIncidentIdInAndRemovedAtIsNull(incidentIds)
				.forEach((link) -> byIncident.computeIfAbsent(link.getIncidentId(), (id) -> new HashSet<>())
					.add(link.getProblemId()));
		}
		Map<UUID, Set<UUID>> byAsset = new LinkedHashMap<>();
		Map<UUID, Problem> known = new LinkedHashMap<>();
		if (!casesByAsset.isEmpty()) {
			for (Problem problem : this.problems.findByAssetIdInAndStatusNot(casesByAsset.keySet(),
					ProblemStatus.WITHDRAWN)) {
				byAsset.computeIfAbsent(problem.getAssetId(), (id) -> new HashSet<>()).add(problem.getId());
				known.put(problem.getId(), problem);
			}
		}
		Set<UUID> linked = new HashSet<>();
		byCase.values().forEach(linked::addAll);
		byIncident.values().forEach(linked::addAll);
		linked.removeAll(known.keySet());
		this.problems.findAllById(linked)
			.stream()
			.filter((problem) -> problem.getStatus() != ProblemStatus.WITHDRAWN)
			.forEach((problem) -> known.put(problem.getId(), problem));
		return new Covered(byAsset, byCase, byIncident, known);
	}

	/** Incidents of one kind at one location. */
	private record Repeated(UUID locationId, String category, List<IncidentRef> incidents) {
	}

	/** Which problems already look at which asset, case and incident. */
	private record Covered(Map<UUID, Set<UUID>> byAsset, Map<UUID, Set<UUID>> byCase, Map<UUID, Set<UUID>> byIncident,
			Map<UUID, Problem> known) {

		/** The problems behind the given sets of ids, each once, in the order of their numbers. */
		List<ProblemSummary> of(Set<UUID> first, Collection<Set<UUID>> others) {
			Set<UUID> ids = new HashSet<>();
			if (first != null) {
				ids.addAll(first);
			}
			others.stream().filter((set) -> set != null).forEach(ids::addAll);
			return ids.stream()
				.map(this.known::get)
				.filter((problem) -> problem != null)
				.sorted(Comparator.comparing(Problem::getProblemNumber))
				.map((problem) -> new ProblemSummary(problem.getId(), problem.getProblemNumber(), problem.getTitle(),
						problem.getStatus()))
				.toList();
		}

	}

	/** A location, by name. */
	record LocationView(UUID id, String code, String name) {

		static LocationView of(UnitRef unit) {
			return new LocationView(unit.id(), unit.code(), unit.name());
		}

	}

	/** A case in a few words. */
	record CaseSummary(UUID id, String caseNumber, String title, String status) {

		static CaseSummary of(CaseRef ref) {
			return new CaseSummary(ref.id(), ref.caseNumber(), ref.title(), ref.status());
		}

	}

	/** An incident in a few words. */
	record IncidentSummary(UUID id, String incidentNumber, String title, String status, Instant startedAt) {

		static IncidentSummary of(IncidentRef ref) {
			return new IncidentSummary(ref.id(), ref.incidentNumber(), ref.title(), ref.status(), ref.startedAt());
		}

	}

	/**
	 * An asset that keeps being reported.
	 *
	 * @param cases the cases that name it, oldest first
	 * @param problems the problems that already look at it or at one of those cases; empty if
	 * nobody has asked why yet
	 */
	record AssetCandidate(AssetLink asset, int caseCount, List<CaseSummary> cases, List<ProblemSummary> problems) {
	}

	/**
	 * A kind of incident that keeps happening at one location.
	 *
	 * @param category the kind of disruption, by name
	 * @param incidents the incidents, oldest first
	 * @param problems the problems that already look at one of those incidents; empty if nobody
	 * has asked why yet
	 */
	record IncidentCandidate(String category, LocationView location, int incidentCount,
			List<IncidentSummary> incidents, List<ProblemSummary> problems) {
	}

	/**
	 * Where trouble repeats.
	 *
	 * @param since the day from which cases and incidents were counted
	 * @param threshold how many times something had to happen to be listed
	 * @param assets the assets most reported first
	 * @param incidents the locations and kinds with the most incidents first
	 */
	record Candidates(LocalDate since, int threshold, List<AssetCandidate> assets, List<IncidentCandidate> incidents) {
	}

}
