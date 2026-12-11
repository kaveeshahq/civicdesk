package com.civicdesk.servicedesk;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

/** Every query here is limited to the current institution automatically. */
@Transactional(readOnly = true)
interface CaseActivityRepository extends JpaRepository<CaseActivity, UUID> {

	List<CaseActivity> findByCaseIdOrderByOccurredAtAscIdAsc(UUID caseId);

}
