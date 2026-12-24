package com.civicdesk.reporting;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.asset.AssetDirectory;
import com.civicdesk.asset.AssetRef;
import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.reporting.Lines.CaseLine;
import com.civicdesk.reporting.Lines.Count;
import com.civicdesk.reporting.Lines.TurnaroundLine;
import com.civicdesk.servicedesk.CaseFigures;
import com.civicdesk.servicedesk.CaseTally;
import com.civicdesk.servicedesk.ClosedCase;
import com.civicdesk.servicedesk.RepairedAsset;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The reports about cases: what is pending and done, how long repairs take, what breaks, and
 * who has how much work.
 */
@Service
@Transactional(readOnly = true)
class CaseReportService {

	/** How many assets the list of the most repaired names. */
	static final int MOST_REPAIRED = 10;

	private static final int OPENED = 0;

	private static final int CLOSED = 1;

	private static final int OPEN = 2;

	private final CaseFigures figures;

	private final ReportReader reader;

	private final OrganizationDirectory organization;

	private final MemberDirectory members;

	private final AssetDirectory assets;

	private final ZoneId timeZone;

	/** @param timeZone decides where a day begins and ends, and so which cases fall in a period */
	CaseReportService(CaseFigures figures, ReportReader reader, OrganizationDirectory organization,
			MemberDirectory members, AssetDirectory assets,
			@Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.figures = figures;
		this.reader = reader;
		this.organization = organization;
		this.members = members;
		this.assets = assets;
		this.timeZone = ZoneId.of(timeZone);
	}

	// --- pending and completed ---------------------------------------------------------------

	CaseReport cases(LocalDate from, LocalDate to, UUID departmentId, UUID locationId, InstitutionAccess access) {
		ReportScope scope = this.reader.forCases(access, departmentId, locationId);
		ReportPeriod period = period(from, to);
		List<CaseTally> opened = this.figures.reported(period.start(this.timeZone), period.end(this.timeZone),
				scope.departmentId(), scope.locationId());
		List<ClosedCase> closed = closed(period, scope);
		List<CaseTally> open = this.figures.open(scope.departmentId(), scope.locationId());

		Ledger<String> stages = new Ledger<>(1);
		open.forEach((tally) -> stages.add(tally.status(), 0, tally.count()));
		List<UUID> departments = new ArrayList<>();
		List<UUID> locations = new ArrayList<>();
		opened.forEach((tally) -> {
			departments.add(tally.departmentId());
			locations.add(tally.locationId());
		});
		open.forEach((tally) -> {
			departments.add(tally.departmentId());
			locations.add(tally.locationId());
		});
		closed.forEach((done) -> {
			departments.add(done.departmentId());
			locations.add(done.locationId());
		});
		Function<UUID, String> departmentNames = Lines.names(departments, this.organization::findDepartments);
		Function<UUID, String> locationNames = Lines.names(locations, this.organization::findLocations);

		return new CaseReport(period, scope,
				new CaseTotals(sum(opened), closed.size(), sum(open)),
				stages.keys()
					.stream()
					.map((status) -> new Count(status, Words.of(status), stages.count(status, 0)))
					.sorted(Count.MOST_FIRST)
					.toList(),
				lines(opened, closed, open, CaseTally::type, ClosedCase::type, Function.identity(), Words::of),
				lines(opened, closed, open, CaseTally::category, ClosedCase::category, Function.identity(), Words::of),
				lines(opened, closed, open, CaseTally::priority, ClosedCase::priority, Function.identity(), Words::of),
				lines(opened, closed, open, CaseTally::departmentId, ClosedCase::departmentId, Lines::key,
						departmentNames),
				lines(opened, closed, open, CaseTally::locationId, ClosedCase::locationId, Lines::key, locationNames),
				ages(this.figures.openSince(scope.departmentId(), scope.locationId()), Instant.now()));
	}

	/** Adds the three kinds of number up under whatever a line is about. */
	private static <K> List<CaseLine> lines(List<CaseTally> opened, List<ClosedCase> closed, List<CaseTally> open,
			Function<CaseTally, K> ofTally, Function<ClosedCase, K> ofClosed, Function<K, String> key,
			Function<K, String> name) {
		Ledger<K> ledger = new Ledger<>(3);
		opened.forEach((tally) -> ledger.add(ofTally.apply(tally), OPENED, tally.count()));
		closed.forEach((done) -> ledger.add(ofClosed.apply(done), CLOSED, 1));
		open.forEach((tally) -> ledger.add(ofTally.apply(tally), OPEN, tally.count()));
		return ledger.keys()
			.stream()
			.map((about) -> new CaseLine(key.apply(about), name.apply(about), ledger.count(about, OPENED),
					ledger.count(about, CLOSED), ledger.count(about, OPEN)))
			.sorted(CaseLine.MOST_FIRST)
			.toList();
	}

	static OpenByAge ages(List<Instant> reportedAt, Instant now) {
		long underSeven = 0;
		long sevenToThirty = 0;
		long overThirty = 0;
		for (Instant reported : reportedAt) {
			long days = Duration.between(reported, now).toDays();
			if (days < 7) {
				underSeven++;
			}
			else if (days <= 30) {
				sevenToThirty++;
			}
			else {
				overThirty++;
			}
		}
		return new OpenByAge(underSeven, sevenToThirty, overThirty);
	}

	// --- how long repairs take ---------------------------------------------------------------

	TurnaroundReport turnaround(LocalDate from, LocalDate to, UUID departmentId, UUID locationId,
			InstitutionAccess access) {
		ReportScope scope = this.reader.forCases(access, departmentId, locationId);
		ReportPeriod period = period(from, to);
		List<ClosedCase> repairs = closed(period, scope).stream().filter(ClosedCase::repair).toList();
		Map<String, List<Duration>> byCategory = new LinkedHashMap<>();
		for (ClosedCase repair : repairs) {
			byCategory.computeIfAbsent(repair.category(), (unused) -> new ArrayList<>()).add(took(repair));
		}
		Days overall = Days.of(repairs.stream().map(CaseReportService::took).toList());
		return new TurnaroundReport(period, scope,
				new Turnaround(overall.count(), overall.average(), overall.median(), overall.longest()),
				byCategory.entrySet()
					.stream()
					.map((entry) -> TurnaroundLine.of(entry.getKey(), Words.of(entry.getKey()),
							Days.of(entry.getValue())))
					.sorted(TurnaroundLine.MOST_FIRST)
					.toList());
	}

	// --- what breaks -------------------------------------------------------------------------

	BreakdownReport breakdowns(LocalDate from, LocalDate to, UUID departmentId, UUID locationId,
			InstitutionAccess access) {
		ReportScope scope = this.reader.forCases(access, departmentId, locationId);
		ReportPeriod period = period(from, to);
		Instant start = period.start(this.timeZone);
		Instant end = period.end(this.timeZone);
		List<CaseTally> repairs = this.figures.breakdowns(start, end, scope.departmentId(), scope.locationId());
		List<RepairedAsset> most = this.figures.mostRepaired(start, end, scope.departmentId(), scope.locationId(),
				MOST_REPAIRED);
		Map<UUID, AssetRef> named = this.assets.findByIds(most.stream().map(RepairedAsset::assetId).toList());
		Function<UUID, String> departmentNames = Lines.names(repairs.stream().map(CaseTally::departmentId).toList(),
				this.organization::findDepartments);
		Function<UUID, String> locationNames = Lines.names(repairs.stream().map(CaseTally::locationId).toList(),
				this.organization::findLocations);
		return new BreakdownReport(period, scope, sum(repairs),
				counts(repairs, CaseTally::category, Function.identity(), Words::of),
				counts(repairs, CaseTally::departmentId, Lines::key, departmentNames),
				counts(repairs, CaseTally::locationId, Lines::key, locationNames),
				most.stream()
					.filter((asset) -> named.containsKey(asset.assetId()))
					.map((asset) -> new RepairedAssetLine(RepairedAssetLine.Asset.of(named.get(asset.assetId())),
							asset.repairs()))
					.toList());
	}

	private static <K> List<Count> counts(List<CaseTally> tallies, Function<CaseTally, K> of,
			Function<K, String> key, Function<K, String> name) {
		Ledger<K> ledger = new Ledger<>(1);
		tallies.forEach((tally) -> ledger.add(of.apply(tally), 0, tally.count()));
		return ledger.keys()
			.stream()
			.map((about) -> new Count(key.apply(about), name.apply(about), ledger.count(about, 0)))
			.sorted(Count.MOST_FIRST)
			.toList();
	}

	// --- who has how much work ---------------------------------------------------------------

	/**
	 * What each person who works on cases has in hand and got done. Everyone who may work on
	 * cases is listed, also with nothing, because who has no work is part of the picture; so
	 * is anyone who still has cases though they no longer work here.
	 */
	WorkloadReport workload(LocalDate from, LocalDate to, InstitutionAccess access) {
		this.reader.requireEveryCase(access);
		ReportPeriod period = period(from, to);
		List<CaseTally> open = this.figures.open(null, null);
		List<ClosedCase> closed = this.figures.closed(period.start(this.timeZone), period.end(this.timeZone), null,
				null);

		Ledger<UUID> ledger = new Ledger<>(2);
		Map<UUID, List<Duration>> took = new LinkedHashMap<>();
		open.forEach((tally) -> ledger.add(tally.assignedTo(), 0, tally.count()));
		for (ClosedCase done : closed) {
			ledger.add(done.assignedTo(), 1, 1);
			took.computeIfAbsent(done.assignedTo(), (unused) -> new ArrayList<>()).add(took(done));
		}
		Set<UUID> ids = new LinkedHashSet<>(ledger.keys());
		ids.remove(null);
		Map<UUID, MemberRef> people = new LinkedHashMap<>(this.members.findByIds(ids));
		for (MemberRef worker : this.members.findActiveHolding(Authorities.INSTITUTION_CASE_MANAGE)) {
			people.putIfAbsent(worker.membershipId(), worker);
		}
		List<WorkloadLine> lines = people.values()
			.stream()
			.map((person) -> new WorkloadLine(
					new WorkloadLine.Person(person.membershipId(), person.displayName(), person.active()),
					ledger.count(person.membershipId(), 0), ledger.count(person.membershipId(), 1),
					Days.of(took.getOrDefault(person.membershipId(), List.of())).average()))
			.sorted(WorkloadLine.MOST_FIRST)
			.toList();
		return new WorkloadReport(period, lines,
				new Unassigned(ledger.count(null, 0), ledger.count(null, 1)));
	}

	// --- shared ------------------------------------------------------------------------------

	private ReportPeriod period(LocalDate from, LocalDate to) {
		return ReportPeriod.of(from, to, LocalDate.now(this.timeZone));
	}

	private List<ClosedCase> closed(ReportPeriod period, ReportScope scope) {
		return this.figures.closed(period.start(this.timeZone), period.end(this.timeZone), scope.departmentId(),
				scope.locationId());
	}

	private static Duration took(ClosedCase done) {
		return Days.between(done.reportedAt(), done.closedAt());
	}

	private static long sum(List<CaseTally> tallies) {
		return tallies.stream().mapToLong(CaseTally::count).sum();
	}

	// --- what the reports look like ----------------------------------------------------------

	/**
	 * @param totals the whole of what the lines below split up
	 * @param byStatus the cases open now, by the stage they are at
	 * @param openByAge the cases open now, by how long ago they were reported
	 */
	record CaseReport(ReportPeriod period, ReportScope scope, CaseTotals totals, List<Count> byStatus,
			List<CaseLine> byType, List<CaseLine> byCategory, List<CaseLine> byPriority, List<CaseLine> byDepartment,
			List<CaseLine> byLocation, OpenByAge openByAge) {
	}

	/**
	 * @param opened reported in the period, whatever became of them
	 * @param closed closed in the period, whenever they were reported
	 * @param openNow neither closed nor cancelled at this moment, whatever the period
	 */
	record CaseTotals(long opened, long closed, long openNow) {
	}

	/** @param sevenToThirtyDays reported seven days ago or more, and thirty or fewer */
	record OpenByAge(long underSevenDays, long sevenToThirtyDays, long overThirtyDays) {
	}

	/** @param overall every repair closed in the period; {@code byCategory} splits them up */
	record TurnaroundReport(ReportPeriod period, ReportScope scope, Turnaround overall,
			List<TurnaroundLine> byCategory) {
	}

	/** Days from being reported to being closed. The three are empty if nothing was closed. */
	record Turnaround(long closed, BigDecimal averageDays, BigDecimal medianDays, BigDecimal longestDays) {
	}

	/**
	 * @param repairs equipment repairs reported in the period and not cancelled
	 * @param mostRepaired the assets those repairs named most often, the most first
	 */
	record BreakdownReport(ReportPeriod period, ReportScope scope, long repairs, List<Count> byCategory,
			List<Count> byDepartment, List<Count> byLocation, List<RepairedAssetLine> mostRepaired) {
	}

	record RepairedAssetLine(Asset asset, long repairs) {

		record Asset(UUID id, String assetNumber, String description) {

			static Asset of(AssetRef asset) {
				return new Asset(asset.id(), asset.assetNumber(), asset.description());
			}

		}

	}

	/** @param unassigned the cases nobody was given */
	record WorkloadReport(ReportPeriod period, List<WorkloadLine> members, Unassigned unassigned) {
	}

	/**
	 * @param openNow the open cases this person has now
	 * @param closed the cases closed in the period that were theirs when they were closed
	 * @param averageDaysToClose from being reported to being closed; empty if they closed none
	 */
	record WorkloadLine(Person member, long openNow, long closed, BigDecimal averageDaysToClose) {

		static final Comparator<WorkloadLine> MOST_FIRST = Comparator.comparingLong(WorkloadLine::openNow)
			.thenComparingLong(WorkloadLine::closed)
			.reversed()
			.thenComparing((line) -> line.member().displayName());

		/** @param active whether they still work here */
		record Person(UUID membershipId, String displayName, boolean active) {
		}

	}

	record Unassigned(long openNow, long closed) {
	}

}
