package com.civicdesk.asset;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Counts assets and maintenance work for reports. Every query is limited to the current
 * institution automatically and counts in the database.
 */
@Service
@Transactional(readOnly = true)
class AssetFiguresService implements AssetFigures {

	/** An asset with whoever holds it now. An asset has at most one holder at a time. */
	private static final String ASSETS = " from Asset a left join AssetAssignment s on s.assetId = a.id"
			+ " and s.endedOn is null";

	private final EntityManager entityManager;

	AssetFiguresService(EntityManager entityManager) {
		this.entityManager = entityManager;
	}

	@Override
	public List<AssetTally> inventory(UUID departmentId, UUID locationId) {
		return query("select a.status, a.category, a.condition, s.departmentId, a.locationId, count(a),"
				+ " count(a.purchaseCost), sum(a.purchaseCost)" + ASSETS + " where a.status <> :withdrawn",
				" group by a.status, a.category, a.condition, s.departmentId, a.locationId", Object[].class,
				departmentId, locationId)
			.setParameter("withdrawn", AssetStatus.WITHDRAWN)
			.getResultList()
			.stream()
			.map((row) -> {
				AssetStatus status = (AssetStatus) row[0];
				AssetCategory category = (AssetCategory) row[1];
				AssetCondition condition = (AssetCondition) row[2];
				return new AssetTally(status.name(), status.label(), status.isOpen(),
						status == AssetStatus.UNDER_REPAIR, category.name(), category.label(), condition.name(),
						condition.label(), (UUID) row[3], (UUID) row[4], (Long) row[5], (Long) row[6],
						money(row[7]));
			})
			.toList();
	}

	@Override
	public WarrantyTally warranties(LocalDate today, LocalDate soonUntil, UUID departmentId, UUID locationId) {
		long expired = 0;
		long endingSoon = 0;
		long later = 0;
		long notRecorded = 0;
		List<Object[]> days = query("select a.warrantyUntil, count(a)" + ASSETS + " where a.status not in :gone",
				" group by a.warrantyUntil", Object[].class, departmentId, locationId)
			.setParameter("gone", EnumSet.of(AssetStatus.DISPOSED, AssetStatus.WITHDRAWN))
			.getResultList();
		for (Object[] row : days) {
			LocalDate until = (LocalDate) row[0];
			long count = (Long) row[1];
			if (until == null) {
				notRecorded += count;
			}
			else if (WarrantyState.on(until, today) == WarrantyState.EXPIRED) {
				expired += count;
			}
			else if (!until.isAfter(soonUntil)) {
				endingSoon += count;
			}
			else {
				later += count;
			}
		}
		return new WarrantyTally(expired, endingSoon, later, notRecorded);
	}

	@Override
	public List<MaintenanceTally> maintenance(LocalDate from, LocalDate to, UUID departmentId, UUID locationId) {
		return query("select m.kind, a.category, s.departmentId, a.locationId, count(m), count(m.cost), sum(m.cost)"
				+ " from AssetMaintenance m join Asset a on a.id = m.assetId"
				+ " left join AssetAssignment s on s.assetId = a.id and s.endedOn is null"
				+ " where m.withdrawnReason is null and m.performedOn >= :from and m.performedOn <= :to",
				" group by m.kind, a.category, s.departmentId, a.locationId", Object[].class, departmentId,
				locationId)
			.setParameter("from", from)
			.setParameter("to", to)
			.getResultList()
			.stream()
			.map((row) -> {
				MaintenanceKind kind = (MaintenanceKind) row[0];
				AssetCategory category = (AssetCategory) row[1];
				return new MaintenanceTally(kind.name(), kind.label(), category.name(), category.label(),
						(UUID) row[2], (UUID) row[3], (Long) row[4], (Long) row[5], money(row[6]));
			})
			.toList();
	}

	/**
	 * A query on assets, narrowed to a department and a location where one is given. The text
	 * is put together from the fixed pieces above only; what a caller sends is always a
	 * parameter.
	 */
	private <T> TypedQuery<T> query(String selectAndWhere, String rest, Class<T> type, UUID departmentId,
			UUID locationId) {
		StringBuilder text = new StringBuilder(selectAndWhere);
		if (departmentId != null) {
			text.append(" and s.departmentId = :departmentId");
		}
		if (locationId != null) {
			text.append(" and a.locationId = :locationId");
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

	/** The sum of no amounts at all is nothing, not an unknown. */
	private static BigDecimal money(Object sum) {
		return (sum != null) ? (BigDecimal) sum : BigDecimal.ZERO;
	}

}
