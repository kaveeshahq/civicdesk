package com.civicdesk.transfer;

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
interface TransferFileRepository extends JpaRepository<TransferFile, UUID> {

	/** A file is always asked for together with its transfer, so one transfer's file cannot be reached through another. */
	Optional<TransferFile> findByIdAndTransferId(UUID id, UUID transferId);

	/** Every file the transfer ever had, withdrawn ones included, in the order they were attached. */
	List<TransferFile> findByTransferIdOrderByCreatedAtAscIdAsc(UUID transferId);

	boolean existsByTransferIdAndSha256AndWithdrawnAtIsNull(UUID transferId, String sha256);

	long countByTransferIdAndWithdrawnAtIsNull(UUID transferId);

	/** How many files each of these transfers has now. Transfers with none are left out. */
	@Query("""
			SELECT f.transferId AS transferId, COUNT(f) AS files
			  FROM TransferFile f
			 WHERE f.transferId IN :transferIds AND f.withdrawnAt IS NULL
			 GROUP BY f.transferId
			""")
	List<FileCount> countCurrentByTransferIds(@Param("transferIds") Collection<UUID> transferIds);

	interface FileCount {

		UUID getTransferId();

		long getFiles();

	}

}
