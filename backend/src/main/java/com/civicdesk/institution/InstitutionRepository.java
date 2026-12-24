package com.civicdesk.institution;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

interface InstitutionRepository extends JpaRepository<Institution, UUID>, JpaSpecificationExecutor<Institution> {

	/** @param code must already be normalised with {@link InstitutionCode#normalize} */
	boolean existsByCode(String code);

	List<Institution> findByStatusOrderByCode(InstitutionStatus status);

}
