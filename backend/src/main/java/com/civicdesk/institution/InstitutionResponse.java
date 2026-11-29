package com.civicdesk.institution;

import java.time.Instant;
import java.util.UUID;

record InstitutionResponse(UUID id, String code, String name, String nameSi, String nameTa, InstitutionType type,
		InstitutionStatus status, String contactEmail, String contactPhone, String address, long version,
		Instant createdAt, Instant updatedAt) {

	static InstitutionResponse from(Institution institution) {
		return new InstitutionResponse(institution.getId(), institution.getCode(), institution.getName(),
				institution.getNameSi(), institution.getNameTa(), institution.getType(), institution.getStatus(),
				institution.getContactEmail(), institution.getContactPhone(), institution.getAddress(),
				institution.getVersion(), institution.getCreatedAt(), institution.getUpdatedAt());
	}

}
