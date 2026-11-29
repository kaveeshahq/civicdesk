package com.civicdesk.institution;

import java.time.Instant;
import java.util.UUID;

record StatusChangeResponse(UUID id, InstitutionStatus fromStatus, InstitutionStatus toStatus, String reason,
		Instant changedAt, UUID changedBy) {

	static StatusChangeResponse from(InstitutionStatusChange change) {
		return new StatusChangeResponse(change.getId(), change.getFromStatus(), change.getToStatus(),
				change.getReason(), change.getChangedAt(), change.getChangedBy());
	}

}
