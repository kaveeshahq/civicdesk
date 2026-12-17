package com.civicdesk.servicedesk;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/** Every query here is limited to the current institution automatically. */
@Transactional(readOnly = true)
interface CaseActivityRepository extends JpaRepository<CaseActivity, UUID> {

	Page<CaseActivity> findByCaseId(UUID caseId, Pageable pageable);

	/** Whether the case has ever been moved to the given stage. */
	boolean existsByCaseIdAndToStatus(UUID caseId, CaseStatus toStatus);

	/** Which of the given cases have ever been moved to the given stage. */
	@Query("""
			select distinct activity.caseId from CaseActivity activity
			 where activity.caseId in :caseIds and activity.toStatus = :toStatus
			""")
	List<UUID> findCaseIdsEverMovedTo(Collection<UUID> caseIds, CaseStatus toStatus);

}
