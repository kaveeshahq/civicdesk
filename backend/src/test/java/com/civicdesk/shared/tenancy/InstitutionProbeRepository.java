package com.civicdesk.shared.tenancy;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface InstitutionProbeRepository extends JpaRepository<InstitutionProbe, UUID> {

}
