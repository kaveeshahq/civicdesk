package com.civicdesk.reporting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import com.civicdesk.asset.AssetFigures;
import com.civicdesk.asset.AssetTally;
import com.civicdesk.asset.MaintenanceTally;
import com.civicdesk.asset.WarrantyTally;
import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.reporting.Lines.AssetLine;
import com.civicdesk.reporting.Lines.MaintenanceLine;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The reports about the asset register: what the institution has, and what was done to it. */
@Service
@Transactional(readOnly = true)
class AssetReportService {

	private final AssetFigures figures;

	private final ReportReader reader;

	private final OrganizationDirectory organization;

	private final ZoneId timeZone;

	private final int warrantyNoticeDays;

	/**
	 * @param warrantyNoticeDays how many days ahead a warranty counts as "ending soon". The
	 * same setting decides when Asset Managers are reminded of one, so that the report and the
	 * reminders agree
	 */
	AssetReportService(AssetFigures figures, ReportReader reader, OrganizationDirectory organization,
			@Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone,
			@Value("${civicdesk.reminders.warranty-notice-days:30}") int warrantyNoticeDays) {
		this.figures = figures;
		this.reader = reader;
		this.organization = organization;
		this.timeZone = ZoneId.of(timeZone);
		this.warrantyNoticeDays = warrantyNoticeDays;
	}

	// --- what the institution has ------------------------------------------------------------

	AssetReport assets(UUID departmentId, UUID locationId, InstitutionAccess access) {
		ReportScope scope = this.reader.forAssets(access, departmentId, locationId);
		boolean whole = this.reader.seesWholeRegister(access);
		LocalDate today = LocalDate.now(this.timeZone);
		List<AssetTally> all = this.figures.inventory(scope.departmentId(), scope.locationId());
		List<AssetTally> kept = all.stream().filter(AssetTally::inRegister).toList();
		Function<UUID, String> departmentNames = Lines.names(kept.stream().map(AssetTally::departmentId).toList(),
				this.organization::findDepartments);
		Function<UUID, String> locationNames = Lines.names(kept.stream().map(AssetTally::locationId).toList(),
				this.organization::findLocations);
		long inRegister = kept.stream().mapToLong(AssetTally::count).sum();
		long withCost = kept.stream().mapToLong(AssetTally::withCost).sum();
		return new AssetReport(today, scope,
				new AssetTotals(inRegister, all.stream().mapToLong(AssetTally::count).sum() - inRegister,
						whole ? Ledger.money(
								kept.stream().map(AssetTally::purchaseValue).reduce(BigDecimal.ZERO, BigDecimal::add))
								: null,
						whole ? inRegister - withCost : null),
				lines(kept, AssetTally::status, Function.identity(), named(kept, AssetTally::status,
						AssetTally::statusLabel), whole),
				lines(kept, AssetTally::category, Function.identity(), named(kept, AssetTally::category,
						AssetTally::categoryLabel), whole),
				lines(kept, AssetTally::condition, Function.identity(), named(kept, AssetTally::condition,
						AssetTally::conditionLabel), whole),
				lines(kept, AssetTally::departmentId, Lines::key, departmentNames, whole),
				lines(kept, AssetTally::locationId, Lines::key, locationNames, whole),
				whole ? warranties(today, scope) : null);
	}

	private Warranties warranties(LocalDate today, ReportScope scope) {
		WarrantyTally warranties = this.figures.warranties(today, today.plusDays(this.warrantyNoticeDays),
				scope.departmentId(), scope.locationId());
		return new Warranties(this.warrantyNoticeDays, warranties.expired(), warranties.endingSoon(),
				warranties.later(), warranties.notRecorded());
	}

	/** @param withValue whether the reader may know what the assets cost */
	private static <K> List<AssetLine> lines(List<AssetTally> tallies, Function<AssetTally, K> of,
			Function<K, String> key, Function<K, String> name, boolean withValue) {
		Ledger<K> ledger = new Ledger<>(1);
		for (AssetTally tally : tallies) {
			ledger.add(of.apply(tally), 0, tally.count());
			ledger.add(of.apply(tally), tally.purchaseValue());
		}
		return ledger.keys()
			.stream()
			.map((about) -> new AssetLine(key.apply(about), name.apply(about), ledger.count(about, 0),
					withValue ? ledger.amount(about) : null))
			.sorted(AssetLine.MOST_FIRST)
			.toList();
	}

	// --- what was done to it -----------------------------------------------------------------

	MaintenanceReport maintenance(LocalDate from, LocalDate to, UUID departmentId, UUID locationId,
			InstitutionAccess access) {
		ReportScope scope = this.reader.forMaintenance(access, departmentId, locationId);
		ReportPeriod period = ReportPeriod.of(from, to, LocalDate.now(this.timeZone));
		List<MaintenanceTally> work = this.figures.maintenance(period.from(), period.to(), scope.departmentId(),
				scope.locationId());
		Function<UUID, String> departmentNames = Lines.names(work.stream().map(MaintenanceTally::departmentId).toList(),
				this.organization::findDepartments);
		Function<UUID, String> locationNames = Lines.names(work.stream().map(MaintenanceTally::locationId).toList(),
				this.organization::findLocations);
		long records = work.stream().mapToLong(MaintenanceTally::count).sum();
		return new MaintenanceReport(period, scope,
				new MaintenanceTotals(records,
						Ledger.money(work.stream().map(MaintenanceTally::cost).reduce(BigDecimal.ZERO, BigDecimal::add)),
						records - work.stream().mapToLong(MaintenanceTally::withCost).sum()),
				work(work, MaintenanceTally::kind, Function.identity(), named(work, MaintenanceTally::kind,
						MaintenanceTally::kindLabel)),
				work(work, MaintenanceTally::category, Function.identity(), named(work, MaintenanceTally::category,
						MaintenanceTally::categoryLabel)),
				work(work, MaintenanceTally::departmentId, Lines::key, departmentNames),
				work(work, MaintenanceTally::locationId, Lines::key, locationNames));
	}

	private static <K> List<MaintenanceLine> work(List<MaintenanceTally> tallies, Function<MaintenanceTally, K> of,
			Function<K, String> key, Function<K, String> name) {
		Ledger<K> ledger = new Ledger<>(1);
		for (MaintenanceTally tally : tallies) {
			ledger.add(of.apply(tally), 0, tally.count());
			ledger.add(of.apply(tally), tally.cost());
		}
		return ledger.keys()
			.stream()
			.map((about) -> new MaintenanceLine(key.apply(about), name.apply(about), ledger.count(about, 0),
					ledger.amount(about)))
			.sorted(MaintenanceLine.MOST_FIRST)
			.toList();
	}

	/** What the register calls a status, category, condition or kind of work. */
	private static <T> Function<String, String> named(List<T> tallies, Function<T, String> code,
			Function<T, String> label) {
		return (wanted) -> tallies.stream()
			.filter((tally) -> code.apply(tally).equals(wanted))
			.map(label)
			.findFirst()
			.orElse(wanted);
	}

	// --- what the reports look like ----------------------------------------------------------

	/**
	 * Everything below {@code totals} is about the assets still in the register: disposed ones
	 * are counted once, in the totals, and assets entered by mistake nowhere.
	 *
	 * <p>A reader who sees only the equipment of their department is told how many assets
	 * there are and nothing about money or warranties: every purchase value, {@code
	 * withoutCost} and {@code warranty} is then empty.
	 * @param asOf the day the register was counted on
	 */
	record AssetReport(LocalDate asOf, ReportScope scope, AssetTotals totals, List<AssetLine> byStatus,
			List<AssetLine> byCategory, List<AssetLine> byCondition, List<AssetLine> byDepartment,
			List<AssetLine> byLocation, Warranties warranty) {
	}

	/**
	 * @param inRegister assets the institution has: in use, in store or under repair
	 * @param disposed assets it had and disposed of
	 * @param purchaseValue what the assets in the register cost, as far as a cost is written down
	 * @param withoutCost how many of them have no purchase cost written down, so that the value
	 * is not taken for more than it is
	 */
	record AssetTotals(long inRegister, long disposed, BigDecimal purchaseValue, Long withoutCost) {
	}

	/**
	 * @param soonDays how many days ahead "ending soon" looks
	 * @param expired the warranty ended before today
	 * @param endingSoon it ends today or within {@code soonDays}
	 * @param later it ends after that
	 * @param notRecorded no warranty is written down
	 */
	record Warranties(int soonDays, long expired, long endingSoon, long later, long notRecorded) {
	}

	/** Departments and locations are those the assets are with today, not when the work was done. */
	record MaintenanceReport(ReportPeriod period, ReportScope scope, MaintenanceTotals totals,
			List<MaintenanceLine> byKind, List<MaintenanceLine> byCategory, List<MaintenanceLine> byDepartment,
			List<MaintenanceLine> byLocation) {
	}

	/**
	 * @param records pieces of work written down for the period; withdrawn records are left out
	 * @param cost what they cost, as far as a cost is written down
	 * @param withoutCost how many say nothing about cost
	 */
	record MaintenanceTotals(long records, BigDecimal cost, long withoutCost) {
	}

}
