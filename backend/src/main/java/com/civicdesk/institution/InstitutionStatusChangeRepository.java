package com.civicdesk.institution;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface InstitutionStatusChangeRepository extends JpaRepository<InstitutionStatusChange, UUID> {

	List<InstitutionStatusChange> findByInstitutionIdOrderByChangedAtAsc(UUID institutionId);

}
