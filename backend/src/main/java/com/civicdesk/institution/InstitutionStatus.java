package com.civicdesk.institution;

import java.util.Set;

/**
 * Where an institution is in its life.
 *
 * <pre>
 * PENDING ──► ACTIVE ◄──► SUSPENDED
 *    │           │            │
 *    └───────────┴────────────┴──► DEACTIVATED (permanent)
 * </pre>
 */
public enum InstitutionStatus {

	/** Created and being set up. Not usable yet. */
	PENDING,

	/** In use. */
	ACTIVE,

	/** Temporarily frozen. Can be reinstated. */
	SUSPENDED,

	/** Closed for good. Its records are kept, but it can never be used again. */
	DEACTIVATED;

	/** Whether an institution in this status may move to {@code target}. */
	public boolean canTransitionTo(InstitutionStatus target) {
		return allowedTargets().contains(target);
	}

	private Set<InstitutionStatus> allowedTargets() {
		return switch (this) {
			case PENDING -> Set.of(ACTIVE, DEACTIVATED);
			case ACTIVE -> Set.of(SUSPENDED, DEACTIVATED);
			case SUSPENDED -> Set.of(ACTIVE, DEACTIVATED);
			case DEACTIVATED -> Set.of();
		};
	}

}
