package com.civicdesk.correspondence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every query here is limited to the current institution automatically, and looks only at
 * links that are still in place.
 */
@Transactional(readOnly = true)
interface LetterCaseLinkRepository extends JpaRepository<LetterCaseLink, UUID> {

	Optional<LetterCaseLink> findByLetterIdAndCaseIdAndRemovedAtIsNull(UUID letterId, UUID caseId);

	/** In the order the links were made. */
	List<LetterCaseLink> findByLetterIdInAndRemovedAtIsNullOrderByCreatedAtAscIdAsc(Collection<UUID> letterIds);

	List<LetterCaseLink> findByCaseIdAndRemovedAtIsNull(UUID caseId);

}
