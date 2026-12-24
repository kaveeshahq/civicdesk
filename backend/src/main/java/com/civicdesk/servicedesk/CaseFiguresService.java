package com.civicdesk.servicedesk;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Counts cases for reports. Every query is limited to the current institution automatically,
 * like every other query on cases, and counts in the database: no case is loaded to be counted.
 */
@Service
@Transactional(readOnly = true)
class CaseFiguresService implements CaseFigures {

	private static final Set<CaseStatus> FINISHED = EnumSet.of(CaseStatus.CLOSED, CaseStatus.CANCELLED);

	private static final String TALLY = "select c.status, c.type, c.category, c.priority, c.departmentId,"
			+ " c.locationId, c.assignedTo, count(c)";

	private static final String TALLY_GROUPS = " group by c.status, c.type, c.category, c.priority, c.departmentId,"
			+ " c.locationId, c.assignedTo";

	private final EntityManager entityManager;

	CaseFiguresService(EntityManager entityManager) {
		this.entityManager = entityManager;
	}

	@Override
	public List<CaseTally> reported(Instant from, Instant until, UUID departmentId, UUID locationId) {
		return tallies(cases(TALLY, "c.createdAt >= :from and c.createdAt < :until", TALLY_GROUPS, Object[].class,
				departmentId, locationId)
			.setParameter("from", from)
			.setParameter("until", until));
	}

	@Override
	public List<CaseTally> open(UUID departmentId, UUID locationId) {
		return tallies(cases(TALLY, "c.status not in :finished", TALLY_GROUPS, Object[].class, departmentId, locationId)
			.setParameter("finished", FINISHED));
	}

	@Override
	public List<Instant> openSince(UUID departmentId, UUID locationId) {
		return cases("select c.createdAt", "c.status not in :finished", " order by c.createdAt", Instant.class,
				departmentId, locationId)
			.setParameter("finished", FINISHED)
			.getResultList();
	}

	@Override
	public CaseSummary summary(UUID departmentId, UUID locationId) {
		long open = 0;
		long unassigned = 0;
		long awaitingApproval = 0;
		for (CaseTally tally : open(departmentId, locationId)) {
			open += tally.count();
			if (tally.assignedTo() == null) {
				unassigned += tally.count();
			}
			if (CaseStatus.AWAITING_APPROVAL.name().equals(tally.status())) {
				awaitingApproval += tally.count();
			}
		}
		return new CaseSummary(open, unassigned, awaitingApproval);
	}

	@Override
	public List<ClosedCase> closed(Instant from, Instant until, UUID departmentId, UUID locationId) {
		return cases("select c.type, c.category, c.priority, c.departmentId, c.locationId, c.assignedTo, c.createdAt,"
				+ " c.closedAt", "c.status = :closed and c.closedAt >= :from and c.closedAt < :until",
				" order by c.closedAt, c.id", Object[].class, departmentId, locationId)
			.setParameter("closed", CaseStatus.CLOSED)
			.setParameter("from", from)
			.setParameter("until", until)
			.getResultList()
			.stream()
			.map((row) -> new ClosedCase(row[0] == CaseType.EQUIPMENT_REPAIR, ((CaseType) row[0]).name(),
					((CaseCategory) row[1]).name(), ((CasePriority) row[2]).name(), (UUID) row[3], (UUID) row[4],
					(UUID) row[5], (Instant) row[6], (Instant) row[7]))
			.toList();
	}

	@Override
	public List<CaseTally> breakdowns(Instant from, Instant until, UUID departmentId, UUID locationId) {
		return tallies(cases(TALLY, repairsReported(), TALLY_GROUPS, Object[].class, departmentId, locationId)
			.setParameter("repair", CaseType.EQUIPMENT_REPAIR)
			.setParameter("cancelled", CaseStatus.CANCELLED)
			.setParameter("from", from)
			.setParameter("until", until));
	}

	@Override
	public List<RepairedAsset> mostRepaired(Instant from, Instant until, UUID departmentId, UUID locationId,
			int limit) {
		return cases("select c.assetId, count(c)", repairsReported() + " and c.assetId is not null",
				" group by c.assetId order by count(c) desc, c.assetId", Object[].class, departmentId, locationId)
			.setParameter("repair", CaseType.EQUIPMENT_REPAIR)
			.setParameter("cancelled", CaseStatus.CANCELLED)
			.setParameter("from", from)
			.setParameter("until", until)
			.setMaxResults(limit)
			.getResultList()
			.stream()
			.map((row) -> new RepairedAsset((UUID) row[0], (Long) row[1]))
			.toList();
	}

	private static String repairsReported() {
		return "c.type = :repair and c.status <> :cancelled and c.createdAt >= :from and c.createdAt < :until";
	}

	/**
	 * A query on cases, narrowed to a department and a location where one is given. The text is
	 * put together from the fixed pieces above only; what a caller sends is always a parameter.
	 */
	private <T> TypedQuery<T> cases(String select, String where, String rest, Class<T> type, UUID departmentId,
			UUID locationId) {
		StringBuilder text = new StringBuilder(select).append(" from ServiceCase c where ").append(where);
		if (departmentId != null) {
			text.append(" and c.departmentId = :departmentId");
		}
		if (locationId != null) {
			text.append(" and c.locationId = :locationId");
		}
		TypedQuery<T> query = this.entityManager.createQuery(text.append(rest).toString(), type);
		if (departmentId != null) {
			query.setParameter("departmentId", departmentId);
		}
		if (locationId != null) {
			query.setParameter("locationId", locationId);
		}
		return query;
	}

	private static List<CaseTally> tallies(TypedQuery<Object[]> query) {
		return query.getResultList()
			.stream()
			.map((row) -> new CaseTally(((CaseStatus) row[0]).name(), ((CaseType) row[1]).name(),
					((CaseCategory) row[2]).name(), ((CasePriority) row[3]).name(), (UUID) row[4], (UUID) row[5],
					(UUID) row[6], (Long) row[7]))
			.toList();
	}

}
