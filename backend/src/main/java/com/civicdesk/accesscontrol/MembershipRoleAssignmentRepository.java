package com.civicdesk.accesscontrol;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

	List<MembershipRoleAssignment> findByMembershipIdInAndRevokedAtIsNull(Collection<UUID> membershipIds);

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

	/** How many working members currently hold the role. */
	@Query("""
			select count(assignment)
			  from MembershipRoleAssignment assignment, InstitutionMembership membership
			 where assignment.membershipId = membership.id
			   and assignment.role = :role
			   and assignment.revokedAt is null
			   and membership.status = com.civicdesk.accesscontrol.MembershipStatus.ACTIVE
			""")
	long countActiveHolders(InstitutionRole role);

	/**
	 * Reads every current assignment of the role and holds a lock on those rows until the
	 * transaction ends. Two requests that would each remove an administrator therefore run
	 * one after the other, and the second one sees what the first one did.
	 */
	@Transactional
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select assignment from MembershipRoleAssignment assignment
			 where assignment.role = :role and assignment.revokedAt is null
			 order by assignment.id
			""")
	List<MembershipRoleAssignment> lockCurrentHolders(InstitutionRole role);

}
