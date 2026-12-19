package com.civicdesk.correspondence;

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
interface LetterFileRepository extends JpaRepository<LetterFile, UUID> {

	/** A file is always asked for together with its letter, so one letter's file cannot be reached through another. */
	Optional<LetterFile> findByIdAndLetterId(UUID id, UUID letterId);

	/** Every file the letter ever had, withdrawn ones included, in the order they were attached. */
	List<LetterFile> findByLetterIdOrderByCreatedAtAscIdAsc(UUID letterId);

	boolean existsByLetterIdAndSha256AndWithdrawnAtIsNull(UUID letterId, String sha256);

	long countByLetterIdAndWithdrawnAtIsNull(UUID letterId);

	/** How many files each of these letters has now. Letters with none are left out. */
	@Query("""
			SELECT f.letterId AS letterId, COUNT(f) AS files
			  FROM LetterFile f
			 WHERE f.letterId IN :letterIds AND f.withdrawnAt IS NULL
			 GROUP BY f.letterId
			""")
	List<FileCount> countCurrentByLetterIds(@Param("letterIds") Collection<UUID> letterIds);

	interface FileCount {

		UUID getLetterId();

		long getFiles();

	}

}
