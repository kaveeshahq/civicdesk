package com.civicdesk.asset;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.asset.AssetService.Person;
import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.organization.UnitRef;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The work done on the assets of the current institution, and each asset's service history:
 * everything that was done with it, from every record that names it.
 *
 * <p>Who may call what is decided before these methods run, by the permissions on the
 * controller.
 */
@Service
class AssetMaintenanceService {

	/** How much of a long account of the work the service history quotes. */
	private static final int SUMMARY_LENGTH = 200;

	private final AssetRepository assets;

	private final AssetMaintenanceRepository records;

	private final AssetAssignmentRepository assignments;

	private final AssetActivityRepository activities;

	private final MemberDirectory members;

	private final OrganizationDirectory organization;

	private final AssetCases cases;

	private final List<AssetRecordSource> sources;

	private final ZoneId timeZone;

	/**
	 * @param sources every module that keeps records naming assets
	 * @param timeZone decides what "today" is, and on which day something happened
	 */
	AssetMaintenanceService(AssetRepository assets, AssetMaintenanceRepository records,
			AssetAssignmentRepository assignments, AssetActivityRepository activities, MemberDirectory members,
			OrganizationDirectory organization, AssetCases cases, List<AssetRecordSource> sources,
			@Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.assets = assets;
		this.records = records;
		this.assignments = assignments;
		this.activities = activities;
		this.members = members;
		this.organization = organization;
		this.cases = cases;
		this.sources = sources;
		this.timeZone = ZoneId.of(timeZone);
	}

	/**
	 * Writes down a piece of work done on an asset. The case it was done under, if one is
	 * named, must be one the caller may see.
	 */
	@Transactional
	MaintenanceView record(UUID assetId, MaintenanceEntry entry, InstitutionAccess access) {
		Asset asset = load(assetId);
		asset.requireOpen();
		if (entry.performedOn().isAfter(LocalDate.now(this.timeZone))) {
			throw new InvalidRequestException("asset.date-in-future",
					"Work cannot have been done in the future. Write it down once it is done.");
		}
		if (asset.getPurchasedOn() != null && entry.performedOn().isBefore(asset.getPurchasedOn())) {
			throw new ConflictException("asset.maintained-before-purchase",
					"The asset was bought on " + asset.getPurchasedOn() + ". Work cannot have been done on it on "
							+ entry.performedOn() + ", before that. Correct whichever is wrong.");
		}
		AssetCase under = (entry.caseId() != null) ? this.cases.findVisibleTo(entry.caseId(), access)
			.orElseThrow(() -> new NotFoundException("case.not-found", "No case has the id " + entry.caseId() + "."))
				: null;
		AssetMaintenance record = this.records.saveAndFlush(AssetMaintenance.record(asset.getId(), entry.performedOn(),
				entry.kind(), entry.description(), entry.performedBy(), entry.cost(), entry.caseId(),
				access.membershipId()));
		note(asset, AssetActivityType.MAINTENANCE_RECORDED, access,
				record.described() + ((under != null) ? ", under " + under.caseNumber() : ""));
		return describe(List.of(record)).get(0);
	}

	/** The work written down for an asset, the latest first, including withdrawn records. */
	@Transactional(readOnly = true)
	Page<MaintenanceView> list(UUID assetId, Pageable pageable) {
		Asset asset = load(assetId);
		Page<AssetMaintenance> page = this.records.findByAssetId(asset.getId(), PageRequest
			.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.DESC, "performedOn", "id")));
		List<MaintenanceView> views = describe(page.getContent());
		return page.map((record) -> views.get(page.getContent().indexOf(record)));
	}

	/** Marks a record as entered by mistake. It stays on record with the reason. */
	@Transactional
	MaintenanceView withdraw(UUID assetId, UUID recordId, String reason, InstitutionAccess access) {
		Asset asset = load(assetId);
		AssetMaintenance record = this.records.findByIdAndAssetId(recordId, asset.getId())
			.orElseThrow(() -> new NotFoundException("asset.maintenance-not-found",
					"This asset has no maintenance record with the id " + recordId + "."));
		asset.requireOpen();
		record.withdraw(reason, access.membershipId());
		this.records.saveAndFlush(record);
		note(asset, AssetActivityType.MAINTENANCE_WITHDRAWN, access,
				record.described() + ". " + record.getWithdrawnReason());
		return describe(List.of(record)).get(0);
	}

	/**
	 * Everything that was done with an asset, the latest first: who held it, the work done on
	 * it, and the cases and transfers that name it. Read from the records themselves each
	 * time, so it always says what they say now. Work that was withdrawn is left out.
	 */
	@Transactional(readOnly = true)
	List<ServiceHistoryEntry> serviceHistory(UUID assetId) {
		Asset asset = load(assetId);
		List<Told> entries = new ArrayList<>();
		List<AssetAssignment> periods = this.assignments.findByAssetIdOrderByAssignedOnDescCreatedAtDesc(asset.getId());
		Map<UUID, MemberRef> holders = this.members.findByIds(
				periods.stream().map(AssetAssignment::getHolderMembershipId).filter(Objects::nonNull).distinct().toList());
		Map<UUID, UnitRef> departments = this.organization.findDepartments(
				periods.stream().map(AssetAssignment::getDepartmentId).filter(Objects::nonNull).distinct().toList());
		for (AssetAssignment period : periods) {
			entries.add(new Told(new ServiceHistoryEntry(ServiceHistoryEntry.Kind.ASSIGNMENT, period.getAssignedOn(),
					period.getId(), null,
					"Held by " + holder(period, holders, departments)
							+ (period.isCurrent() ? "" : " until " + period.getEndedOn()),
					period.isCurrent() ? "CURRENT" : "ENDED"), period.getCreatedAt()));
		}
		List<AssetMaintenance> work = this.records.findByAssetIdAndWithdrawnReasonIsNull(asset.getId());
		Map<UUID, AssetCase> under = this.cases
			.findByIds(work.stream().map(AssetMaintenance::getCaseId).filter(Objects::nonNull).distinct().toList());
		for (AssetMaintenance record : work) {
			AssetCase linked = (record.getCaseId() != null) ? under.get(record.getCaseId()) : null;
			entries.add(new Told(new ServiceHistoryEntry(ServiceHistoryEntry.Kind.MAINTENANCE, record.getPerformedOn(),
					record.getId(), (linked != null) ? linked.caseNumber() : null, record.getKind().label() + " by "
							+ record.getPerformedBy() + ": " + shortened(record.getDescription()),
					null), record.getCreatedAt()));
		}
		for (AssetRecordSource source : this.sources) {
			for (AssetRecord record : source.recordsOf(asset.getId())) {
				entries.add(new Told(new ServiceHistoryEntry(ServiceHistoryEntry.Kind.valueOf(record.kind().name()),
						LocalDate.ofInstant(record.since(), this.timeZone), record.id(), record.reference(),
						record.summary(), record.status()), record.since()));
			}
		}
		// The latest first. Within a day, what was written down last comes first, so the
		// story of a busy day still reads in order.
		entries.sort(Comparator.comparing((Told told) -> told.entry().date())
			.thenComparing(Told::writtenAt)
			.thenComparing((told) -> told.entry().id())
			.reversed());
		return entries.stream().map(Told::entry).toList();
	}

	/**
	 * A line of the service history with the moment its record was written, which orders
	 * the lines of one day and is not shown.
	 */
	private record Told(ServiceHistoryEntry entry, Instant writtenAt) {
	}

	private static String holder(AssetAssignment period, Map<UUID, MemberRef> holders,
			Map<UUID, UnitRef> departments) {
		String person = period.getHolderName();
		if (period.getHolderMembershipId() != null) {
			MemberRef member = holders.get(period.getHolderMembershipId());
			person = (member != null) ? member.displayName() : "(unknown member)";
		}
		UnitRef unit = (period.getDepartmentId() != null) ? departments.get(period.getDepartmentId()) : null;
		String department = (period.getDepartmentId() == null) ? null
				: (unit != null) ? unit.name() : "(unknown department)";
		if (person == null) {
			return department;
		}
		return (department != null) ? person + " (" + department + ")" : person;
	}

	private static String shortened(String text) {
		return (text.length() <= SUMMARY_LENGTH) ? text : text.substring(0, SUMMARY_LENGTH - 1).stripTrailing() + "…";
	}

	private List<MaintenanceView> describe(List<AssetMaintenance> found) {
		Set<UUID> people = new HashSet<>();
		for (AssetMaintenance record : found) {
			people.add(record.getRecordedBy());
			people.add(record.getWithdrawnBy());
		}
		people.remove(null);
		Map<UUID, MemberRef> names = this.members.findByIds(people);
		Map<UUID, AssetCase> under = this.cases
			.findByIds(found.stream().map(AssetMaintenance::getCaseId).filter(Objects::nonNull).distinct().toList());
		return found.stream()
			.map((record) -> new MaintenanceView(record.getId(), record.getPerformedOn(), record.getKind(),
					record.getDescription(), record.getPerformedBy(), record.getCost(),
					(record.getCaseId() != null) ? under.get(record.getCaseId()) : null,
					Person.of(names.get(record.getRecordedBy())), record.isWithdrawn(), record.getWithdrawnReason(),
					(record.getWithdrawnBy() != null) ? Person.of(names.get(record.getWithdrawnBy())) : null,
					record.getCreatedAt()))
			.toList();
	}

	private void note(Asset asset, AssetActivityType type, InstitutionAccess access, String note) {
		this.activities.save(AssetActivity.of(asset.getId(), type, access.membershipId(), note));
	}

	private Asset load(UUID id) {
		return this.assets.findById(id)
			.orElseThrow(() -> new NotFoundException("asset.not-found", "No asset has the id " + id + "."));
	}

	/**
	 * What is written down about a piece of work.
	 *
	 * @param performedOn the day it was done
	 * @param description what was done
	 * @param performedBy who did it, in words
	 * @param cost what it cost, in rupees, if anything
	 * @param caseId the case it was done under, if any
	 */
	record MaintenanceEntry(LocalDate performedOn, MaintenanceKind kind, String description, String performedBy,
			BigDecimal cost, UUID caseId) {
	}

	/**
	 * A piece of work as shown to someone who may see the register.
	 *
	 * @param linkedCase the case it was done under, if any
	 * @param recordedBy who wrote it down
	 * @param withdrawn whether the record was entered by mistake
	 * @param withdrawnReason why, if it was
	 */
	record MaintenanceView(UUID id, LocalDate performedOn, MaintenanceKind kind, String description,
			String performedBy, BigDecimal cost, AssetCase linkedCase, Person recordedBy, boolean withdrawn,
			String withdrawnReason, Person withdrawnBy, Instant recordedAt) {
	}

	/**
	 * One line of an asset's service history.
	 *
	 * @param date the day it happened or began: the day the asset was given out, the work was
	 * done, the case was reported, the transfer was asked for, the incident began, the problem
	 * was written down or the procurement request was handed in
	 * @param id the record itself: an assignment, a maintenance record, a case, a transfer, an
	 * incident, a problem or a procurement request
	 * @param reference what people quote for it, such as a case or transfer number; for work,
	 * the case it was done under; absent otherwise
	 * @param summary what it was, in a sentence
	 * @param status the stage a case, transfer, incident, problem or procurement request is at, or
	 * whether a holder still has the asset; absent for work
	 */
	record ServiceHistoryEntry(Kind kind, LocalDate date, UUID id, String reference, String summary, String status) {

		enum Kind {

			/** Someone was given the asset. */
			ASSIGNMENT,

			/** Work was done on it. */
			MAINTENANCE,

			/** A case names it. */
			CASE,

			/** A transfer names it. */
			TRANSFER,

			/** An incident names it as the asset at fault. */
			INCIDENT,

			/** A problem is about trouble it keeps having. */
			PROBLEM,

			/** Something was asked to be bought to repair or replace it. */
			PROCUREMENT

		}

	}

}
