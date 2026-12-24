package com.civicdesk.audit;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** Lines are added and read. There is nothing here to change or remove one with. */
interface PlatformAuditEventRepository
		extends JpaRepository<PlatformAuditEvent, UUID>, JpaSpecificationExecutor<PlatformAuditEvent> {

}
