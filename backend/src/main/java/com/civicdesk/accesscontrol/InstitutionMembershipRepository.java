package com.civicdesk.accesscontrol;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every query here is limited to the current institution automatically.
 *
 * <p>The annotation matters. The built-in methods such as {@code save} and {@code count} run in
 * a transaction of their own, but the query methods declared below would not. Outside a
 * transaction the database is never told which institution the work is for, and row-level
 * security then hides every row. Making the whole repository transactional removes that trap.
 */
@Transactional(readOnly = true)
interface InstitutionMembershipRepository
		extends JpaRepository<InstitutionMembership, UUID>, JpaSpecificationExecutor<InstitutionMembership> {

	Optional<InstitutionMembership> findByUserId(UUID userId);

	Optional<InstitutionMembership> findByInvitationTokenHash(String invitationTokenHash);

	List<InstitutionMembership> findByDepartmentIdAndStatus(UUID departmentId, MembershipStatus status);

}
