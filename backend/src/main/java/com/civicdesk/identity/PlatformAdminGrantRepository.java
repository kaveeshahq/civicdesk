package com.civicdesk.identity;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface PlatformAdminGrantRepository extends JpaRepository<PlatformAdminGrant, UUID> {

	boolean existsByUserIdAndRevokedAtIsNull(UUID userId);

}
