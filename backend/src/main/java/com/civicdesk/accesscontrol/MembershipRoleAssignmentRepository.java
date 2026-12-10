package com.civicdesk.accesscontrol;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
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
interface MembershipRoleAssignmentRepository extends JpaRepository<MembershipRoleAssignment, UUID> {

	List<MembershipRoleAssignment> findByMembershipIdAndRevokedAtIsNull(UUID membershipId);

	boolean existsByMembershipIdAndRoleAndRevokedAtIsNull(UUID membershipId, InstitutionRole role);

	/** How many people currently hold the role and are invited or active members. */
	@Query("""
			select count(assignment)
			  from MembershipRoleAssignment assignment, InstitutionMembership membership
			 where assignment.membershipId = membership.id
			   and assignment.role = :role
			   and assignment.revokedAt is null
			   and membership.status in (com.civicdesk.accesscontrol.MembershipStatus.INVITED,
			                             com.civicdesk.accesscontrol.MembershipStatus.ACTIVE)
			""")
	long countInvitedOrActiveHolders(InstitutionRole role);

}
