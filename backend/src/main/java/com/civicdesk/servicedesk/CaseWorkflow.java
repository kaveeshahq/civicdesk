package com.civicdesk.servicedesk;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import com.civicdesk.shared.error.ConflictException;

/**
 * Which stage a case may move to next. There is one set of rules per kind of case.
 *
 * <p><strong>Service request</strong>
 * <pre>
 * REPORTED ──► IN_PROGRESS ◄──► WAITING
 *                  │  ▲            │
 *                  ▼  │            │
 *               RESOLVED ◄─────────┘
 *                  │
 *                  ▼
 *                CLOSED
 * </pre>
 * Work can pause and resume (WAITING), and a case marked RESOLVED can be taken up again if
 * the fix did not hold. It can be cancelled at any point before it is RESOLVED.
 *
 * <p><strong>Equipment repair</strong>
 * <pre>
 * REPORTED ─► LETTER_PREPARED ─► AWAITING_TRANSFER ─► DISPATCHED ─► RECEIVED
 *     │                                                                │
 *     └──────────────── (repaired on site) ───────────────► UNDER_INSPECTION
 *                                                              │        │
 *                                                              ▼        │
 *                                                     AWAITING_APPROVAL │
 *                                                              │        │
 *                                                              ▼        ▼
 *                                                            REPAIRING ─┴─► RETURNED ─► CLOSED
 * </pre>
 * A repair never moves backwards. Two rules follow the equipment itself:
 * <ul>
 * <li>Equipment can only be RECEIVED after it was DISPATCHED.</li>
 * <li>Equipment that was sent away must be RETURNED before the case can be CLOSED.
 * Equipment that never left can be closed straight from inspection or repair, and cannot be
 * "returned".</li>
 * </ul>
 * A repair can be cancelled only until the equipment is dispatched: after that it has to be
 * followed until it is back.
 */
final class CaseWorkflow {

	private static final Map<CaseStatus, Set<CaseStatus>> SERVICE_REQUEST = new EnumMap<>(CaseStatus.class);

	private static final Map<CaseStatus, Set<CaseStatus>> EQUIPMENT_REPAIR = new EnumMap<>(CaseStatus.class);

	/** Stages a repair can be closed from directly, provided the equipment never left. */
	private static final Set<CaseStatus> ON_SITE_WORK = EnumSet.of(CaseStatus.UNDER_INSPECTION,
			CaseStatus.AWAITING_APPROVAL, CaseStatus.REPAIRING);

	static {
		SERVICE_REQUEST.put(CaseStatus.REPORTED, EnumSet.of(CaseStatus.IN_PROGRESS, CaseStatus.CANCELLED));
		SERVICE_REQUEST.put(CaseStatus.IN_PROGRESS,
				EnumSet.of(CaseStatus.WAITING, CaseStatus.RESOLVED, CaseStatus.CANCELLED));
		SERVICE_REQUEST.put(CaseStatus.WAITING,
				EnumSet.of(CaseStatus.IN_PROGRESS, CaseStatus.RESOLVED, CaseStatus.CANCELLED));
		SERVICE_REQUEST.put(CaseStatus.RESOLVED, EnumSet.of(CaseStatus.CLOSED, CaseStatus.IN_PROGRESS));

		EQUIPMENT_REPAIR.put(CaseStatus.REPORTED,
				EnumSet.of(CaseStatus.LETTER_PREPARED, CaseStatus.UNDER_INSPECTION, CaseStatus.CANCELLED));
		EQUIPMENT_REPAIR.put(CaseStatus.LETTER_PREPARED,
				EnumSet.of(CaseStatus.AWAITING_TRANSFER, CaseStatus.CANCELLED));
		EQUIPMENT_REPAIR.put(CaseStatus.AWAITING_TRANSFER, EnumSet.of(CaseStatus.DISPATCHED, CaseStatus.CANCELLED));
		EQUIPMENT_REPAIR.put(CaseStatus.DISPATCHED, EnumSet.of(CaseStatus.RECEIVED));
		EQUIPMENT_REPAIR.put(CaseStatus.RECEIVED, EnumSet.of(CaseStatus.UNDER_INSPECTION));
		EQUIPMENT_REPAIR.put(CaseStatus.UNDER_INSPECTION, EnumSet.of(CaseStatus.AWAITING_APPROVAL,
				CaseStatus.REPAIRING, CaseStatus.RETURNED, CaseStatus.CLOSED));
		EQUIPMENT_REPAIR.put(CaseStatus.AWAITING_APPROVAL,
				EnumSet.of(CaseStatus.REPAIRING, CaseStatus.RETURNED, CaseStatus.CLOSED));
		EQUIPMENT_REPAIR.put(CaseStatus.REPAIRING, EnumSet.of(CaseStatus.RETURNED, CaseStatus.CLOSED));
		EQUIPMENT_REPAIR.put(CaseStatus.RETURNED, EnumSet.of(CaseStatus.CLOSED));
	}

	private CaseWorkflow() {
	}

	/**
	 * The stages a case may move to from where it is now.
	 * @param dispatched whether the equipment has been sent away at any point; always
	 * {@code false} for a service request
	 */
	static Set<CaseStatus> next(CaseType type, CaseStatus from, boolean dispatched) {
		Map<CaseStatus, Set<CaseStatus>> rules = (type == CaseType.SERVICE_REQUEST) ? SERVICE_REQUEST
				: EQUIPMENT_REPAIR;
		Set<CaseStatus> allowed = EnumSet.noneOf(CaseStatus.class);
		allowed.addAll(rules.getOrDefault(from, Set.of()));
		if (type == CaseType.EQUIPMENT_REPAIR) {
			if (dispatched && ON_SITE_WORK.contains(from)) {
				// The equipment is away from where it belongs: it has to come back first.
				allowed.remove(CaseStatus.CLOSED);
			}
			if (!dispatched) {
				// There is nothing to return.
				allowed.remove(CaseStatus.RETURNED);
			}
		}
		return allowed;
	}

	/** @throws ConflictException if the move is not allowed, saying which moves are */
	static void requireAllowed(CaseType type, CaseStatus from, CaseStatus to, boolean dispatched) {
		Set<CaseStatus> allowed = next(type, from, dispatched);
		if (!allowed.contains(to)) {
			throw new ConflictException("case.invalid-status-transition", "A case that is " + from + " cannot become "
					+ to + ". " + (allowed.isEmpty() ? "It is finished." : "It can become: " + allowed + "."));
		}
	}

}
