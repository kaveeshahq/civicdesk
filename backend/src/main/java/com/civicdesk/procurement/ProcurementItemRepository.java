package com.civicdesk.procurement;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

/** Every query here is limited to the current institution automatically. */
@Transactional(readOnly = true)
interface ProcurementItemRepository extends JpaRepository<ProcurementItem, UUID> {

	/** The lines a request has now, in their order. */
	List<ProcurementItem> findByRequestIdAndRemovedAtIsNullOrderByLineNumberAsc(UUID requestId);

	/** The lines these requests have now, each request's in their order. */
	List<ProcurementItem> findByRequestIdInAndRemovedAtIsNullOrderByLineNumberAsc(Collection<UUID> requestIds);

	long countByRequestIdAndRemovedAtIsNull(UUID requestId);

}
