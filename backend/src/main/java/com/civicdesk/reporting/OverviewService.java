package com.civicdesk.reporting;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.civicdesk.asset.AssetFigures;
import com.civicdesk.asset.AssetTally;
import com.civicdesk.incident.IncidentFigures;
import com.civicdesk.incident.IncidentSummary;
import com.civicdesk.procurement.ProcurementFigures;
import com.civicdesk.procurement.ProcurementSummary;
import com.civicdesk.reporting.ReportReader.Reach;
import com.civicdesk.reporting.ReportScope.Unit;
import com.civicdesk.servicedesk.CaseFigures;
import com.civicdesk.servicedesk.CaseSummary;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import com.civicdesk.transfer.TransferFigures;
import com.civicdesk.transfer.TransferSummary;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The headline numbers, for the first screen somebody sees. Each part is about one kind of
 * record and is simply left out for a reader who may not see that kind, so the same request
 * serves an Administrator, a store keeper and a department manager.
 */
@Service
@Transactional(readOnly = true)
class OverviewService {

	private final ReportReader reader;

	private final CaseFigures cases;

	private final AssetFigures assets;

	private final TransferFigures transfers;

	private final IncidentFigures incidents;

	private final ProcurementFigures procurement;

	private final ZoneId timeZone;

	private final int warrantyNoticeDays;

	OverviewService(ReportReader reader, CaseFigures cases, AssetFigures assets, TransferFigures transfers,
			IncidentFigures incidents, ProcurementFigures procurement,
			@Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone,
			@Value("${civicdesk.reminders.warranty-notice-days:30}") int warrantyNoticeDays) {
		this.reader = reader;
		this.cases = cases;
		this.assets = assets;
		this.transfers = transfers;
		this.incidents = incidents;
		this.procurement = procurement;
		this.timeZone = ZoneId.of(timeZone);
		this.warrantyNoticeDays = warrantyNoticeDays;
	}

	Overview overview(InstitutionAccess access) {
		return new Overview(Instant.now().truncatedTo(ChronoUnit.SECONDS),
				this.reader.ofCases(access).map(this::cases).orElse(null),
				this.reader.ofAssets(access)
					.map((reach) -> assets(reach, this.reader.seesWholeRegister(access)))
					.orElse(null),
				access.may(Authorities.INSTITUTION_TRANSFER_VIEW) ? transfers() : null,
				access.may(Authorities.INSTITUTION_INCIDENT_VIEW_CURRENT) ? incidents() : null,
				this.reader.ofProcurement(access).map(this::procurement).orElse(null));
	}

	private Cases cases(Reach reach) {
		CaseSummary summary = this.cases.summary(reach.departmentId(), null);
		return new Cases(this.reader.departmentOf(reach), summary.open(), summary.unassigned(),
				summary.awaitingApproval());
	}

	private Assets assets(Reach reach, boolean whole) {
		LocalDate today = LocalDate.now(this.timeZone);
		List<AssetTally> kept = this.assets.inventory(reach.departmentId(), null)
			.stream()
			.filter(AssetTally::inRegister)
			.toList();
		return new Assets(this.reader.departmentOf(reach), kept.stream().mapToLong(AssetTally::count).sum(),
				kept.stream().filter(AssetTally::underRepair).mapToLong(AssetTally::count).sum(),
				whole ? this.assets.warranties(today, today.plusDays(this.warrantyNoticeDays), reach.departmentId(), null)
					.endingSoon() : null);
	}

	private Transfers transfers() {
		TransferSummary summary = this.transfers.summary();
		return new Transfers(summary.waitingToLeave(), summary.onTheWay());
	}

	private Incidents incidents() {
		IncidentSummary summary = this.incidents.summary();
		return new Incidents(summary.current(), summary.major());
	}

	private Procurement procurement(Reach reach) {
		ProcurementSummary summary = this.procurement.summary(reach.departmentId());
		return new Procurement(this.reader.departmentOf(reach), summary.awaitingDecision(), summary.awaitingOrder(),
				summary.awaitingDelivery());
	}

	/**
	 * Each part is empty for a reader who may not see that kind of record. Where a part has a
	 * {@code department}, the numbers are that department's only; where it is empty they are
	 * the whole institution's.
	 * @param asOf when the numbers were counted
	 */
	record Overview(Instant asOf, Cases cases, Assets assets, Transfers transfers, Incidents incidents,
			Procurement procurement) {
	}

	/**
	 * @param open neither closed nor cancelled
	 * @param unassigned open, and nobody works on them
	 * @param awaitingApproval open, and waiting for somebody to approve or refuse the repair
	 */
	record Cases(Unit department, long open, long unassigned, long awaitingApproval) {
	}

	/**
	 * @param inRegister in use, in store or under repair
	 * @param warrantyEndingSoon the warranty ends today or within the days the system looks
	 * ahead; empty for a reader who sees only their department's equipment, as warranties are
	 * not shown to them
	 */
	record Assets(Unit department, long inRegister, long underRepair, Long warrantyEndingSoon) {
	}

	/**
	 * @param waitingToLeave asked for, and the item has not left yet
	 * @param onTheWay the item left and nobody has said that it arrived
	 */
	record Transfers(long waitingToLeave, long onTheWay) {
	}

	/**
	 * @param current open, being investigated, or only worked around
	 * @param major how many of those are major
	 */
	record Incidents(long current, long major) {
	}

	/**
	 * @param awaitingDecision handed in, and waiting for an approval
	 * @param awaitingOrder approved, and nothing was ordered yet
	 * @param awaitingDelivery ordered, and it has not arrived
	 */
	record Procurement(Unit department, long awaitingDecision, long awaitingOrder, long awaitingDelivery) {
	}

}
