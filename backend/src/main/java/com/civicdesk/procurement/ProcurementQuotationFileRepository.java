package com.civicdesk.procurement;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Every query here is limited to the current institution automatically. */
@Transactional(readOnly = true)
interface ProcurementQuotationFileRepository extends JpaRepository<ProcurementQuotationFile, UUID> {

	/** A file is always asked for together with its quotation, so it cannot be reached through another. */
	Optional<ProcurementQuotationFile> findByIdAndQuotationId(UUID id, UUID quotationId);

	/** Every file the quotation ever had, withdrawn ones included, in the order they were attached. */
	List<ProcurementQuotationFile> findByQuotationIdOrderByCreatedAtAscIdAsc(UUID quotationId);

	boolean existsByQuotationIdAndSha256AndWithdrawnAtIsNull(UUID quotationId, String sha256);

	long countByQuotationIdAndWithdrawnAtIsNull(UUID quotationId);

	/** How many files each of these quotations has now. Quotations with none are left out. */
	@Query("""
			SELECT f.quotationId AS quotationId, COUNT(f) AS files
			  FROM ProcurementQuotationFile f
			 WHERE f.quotationId IN :quotationIds AND f.withdrawnAt IS NULL
			 GROUP BY f.quotationId
			""")
	List<FileCount> countCurrentByQuotationIds(@Param("quotationIds") Collection<UUID> quotationIds);

	interface FileCount {

		UUID getQuotationId();

		long getFiles();

	}

}
