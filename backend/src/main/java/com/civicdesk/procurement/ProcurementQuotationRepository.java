package com.civicdesk.procurement;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

/** Every query here is limited to the current institution automatically. */
@Transactional(readOnly = true)
interface ProcurementQuotationRepository extends JpaRepository<ProcurementQuotation, UUID> {

	/** A quotation is always asked for together with its request, so it cannot be reached through another. */
	Optional<ProcurementQuotation> findByIdAndRequestId(UUID id, UUID requestId);

	/** Every quotation the request ever had, withdrawn ones included, in the order they were added. */
	List<ProcurementQuotation> findByRequestIdOrderByCreatedAtAscIdAsc(UUID requestId);

	/** The quotations that count: not withdrawn. */
	List<ProcurementQuotation> findByRequestIdAndWithdrawnAtIsNull(UUID requestId);

	List<ProcurementQuotation> findByRequestIdInAndWithdrawnAtIsNull(Collection<UUID> requestIds);

	long countByRequestIdAndWithdrawnAtIsNull(UUID requestId);

	/** The quotation the request recommends, if it recommends one. */
	Optional<ProcurementQuotation> findByRequestIdAndRecommendedTrue(UUID requestId);

}
