package com.civicdesk.accesscontrol;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.civicdesk.identity.UserAccounts;
import com.civicdesk.identity.UserRef;
import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.organization.UnitRef;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases for managing the people of the current institution. Every method works on the
 * current institution only; a member of another institution simply does not exist as far as
 * this class can tell.
 */
@Service
class MemberService {

	static final Set<String> SORTABLE_FIELDS = Set.of("createdAt", "status");

	private final InstitutionMembershipRepository memberships;

	private final MembershipRoles membershipRoles;

	private final MemberPlacement placement;

	private final UserAccounts accounts;

	private final OrganizationDirectory organization;

	private final MemberAudit audit;

	MemberService(InstitutionMembershipRepository memberships, MembershipRoles membershipRoles,
			MemberPlacement placement, UserAccounts accounts, OrganizationDirectory organization, MemberAudit audit) {
		this.memberships = memberships;
		this.membershipRoles = membershipRoles;
		this.placement = placement;
		this.accounts = accounts;
		this.organization = organization;
		this.audit = audit;
	}

	/**
	 * @param status only members in this status; {@code null} means everyone except those who
	 * have been removed
	 * @param role only members currently holding this role, or {@code null} for any
	 */
	@Transactional(readOnly = true)
	Page<MemberView> search(MembershipStatus status, InstitutionRole role, UUID departmentId, UUID locationId,
			Pageable pageable) {
		for (Sort.Order order : pageable.getSort()) {
			if (!SORTABLE_FIELDS.contains(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. Sortable fields: " + String.join(", ", SORTABLE_FIELDS.stream().sorted().toList()) + ".");
			}
		}
		Page<InstitutionMembership> page = this.memberships.findAll(matching(status, role, departmentId, locationId),
				pageable);
		List<MemberView> views = describe(page.getContent());
		return page.map((membership) -> views.get(page.getContent().indexOf(membership)));
	}

	@Transactional(readOnly = true)
	MemberView get(UUID membershipId) {
		return describe(load(membershipId));
	}

	/**
	 * Sets a member's roles and where they are placed.
	 * @param actorId the signed-in user making the change
	 * @param actorMembershipId their membership
	 */
	@Transactional
	MemberView update(UUID membershipId, Set<InstitutionRole> roles, UUID departmentId, UUID locationId,
			UUID actorId, UUID actorMembershipId) {
		this.membershipRoles.serialiseAdministratorChanges();
		InstitutionMembership membership = load(membershipId);
		if (membership.getStatus() == MembershipStatus.REMOVED) {
			throw new ConflictException("membership.removed",
					"This person is no longer a member. Invite them again to change their roles.");
		}
		// Only a new placement has to be in use. A member already in a department that was
		// later deactivated can stay there while something else about them is edited.
		if (!Objects.equals(departmentId, membership.getDepartmentId())) {
			this.placement.requireUsableDepartment(departmentId);
		}
		if (!Objects.equals(locationId, membership.getLocationId())) {
			this.placement.requireUsableLocation(locationId);
		}
		Set<InstitutionRole> rolesBefore = this.membershipRoles.currentRolesOf(List.of(membershipId))
			.getOrDefault(membershipId, Set.of());
		UUID departmentBefore = membership.getDepartmentId();
		UUID locationBefore = membership.getLocationId();
		membership.placeIn(departmentId, locationId);
		this.memberships.saveAndFlush(membership);
		this.membershipRoles.replace(membershipId, roles, actorId);
		this.membershipRoles.requireAWorkingAdministrator();
		this.audit.changed(membership, rolesBefore, roles, departmentBefore, locationBefore, actorMembershipId);
		return describe(membership);
	}

	/** @param actorMembershipId the membership of the signed-in user, who may not suspend themself */
	@Transactional
	MemberView suspend(UUID membershipId, UUID actorMembershipId) {
		requireSomeoneElse(membershipId, actorMembershipId);
		this.membershipRoles.serialiseAdministratorChanges();
		InstitutionMembership membership = load(membershipId);
		membership.suspend();
		this.memberships.saveAndFlush(membership);
		this.membershipRoles.requireAWorkingAdministrator();
		this.audit.suspended(membership, actorMembershipId);
		return describe(membership);
	}

	@Transactional
	MemberView reinstate(UUID membershipId, UUID actorMembershipId) {
		InstitutionMembership membership = load(membershipId);
		membership.reinstate();
		this.memberships.saveAndFlush(membership);
		this.audit.reinstated(membership, actorMembershipId);
		return describe(membership);
	}

	/**
	 * Ends a membership and withdraws all its roles. For someone who has not accepted yet,
	 * this cancels their invitation.
	 * @param actorId the signed-in user making the change
	 * @param actorMembershipId the membership of the signed-in user, who may not remove themself
	 */
	@Transactional
	MemberView remove(UUID membershipId, UUID actorId, UUID actorMembershipId) {
		requireSomeoneElse(membershipId, actorMembershipId);
		this.membershipRoles.serialiseAdministratorChanges();
		InstitutionMembership membership = load(membershipId);
		boolean wasInvited = membership.getStatus() == MembershipStatus.INVITED;
		membership.remove();
		this.memberships.saveAndFlush(membership);
		this.membershipRoles.revokeAll(membershipId, actorId);
		this.membershipRoles.requireAWorkingAdministrator();
		this.audit.removed(membership, wasInvited, actorMembershipId);
		return describe(membership);
	}

	private static void requireSomeoneElse(UUID membershipId, UUID actorMembershipId) {
		if (membershipId.equals(actorMembershipId)) {
			throw new ConflictException("membership.cannot-change-own-status",
					"You cannot suspend or remove yourself. Ask another administrator.");
		}
	}

	private InstitutionMembership load(UUID membershipId) {
		return this.memberships.findById(membershipId)
			.orElseThrow(() -> new NotFoundException("membership.not-found",
					"No member has the id " + membershipId + "."));
	}

	private MemberView describe(InstitutionMembership membership) {
		return describe(List.of(membership)).get(0);
	}

	/**
	 * Gathers what is needed to show members: names and emails from the accounts, their roles,
	 * and the names of their departments and locations. Each is fetched once for the whole
	 * list, not once per member.
	 */
	private List<MemberView> describe(List<InstitutionMembership> members) {
		List<UUID> membershipIds = members.stream().map(InstitutionMembership::getId).toList();
		Map<UUID, UserRef> users = this.accounts
			.findByIds(members.stream().map(InstitutionMembership::getUserId).toList());
		Map<UUID, Set<InstitutionRole>> roles = this.membershipRoles.currentRolesOf(membershipIds);
		Map<UUID, UnitRef> departments = this.organization.findDepartments(
				members.stream().map(InstitutionMembership::getDepartmentId).filter(Objects::nonNull).toList());
		Map<UUID, UnitRef> locations = this.organization.findLocations(
				members.stream().map(InstitutionMembership::getLocationId).filter(Objects::nonNull).toList());

		List<MemberView> views = new ArrayList<>();
		for (InstitutionMembership member : members) {
			UserRef user = users.get(member.getUserId());
			views.add(new MemberView(member.getId(), member.getUserId(), user.email(), user.displayName(),
					member.getStatus(),
					roles.getOrDefault(member.getId(), Set.of()).stream().map(Enum::name).sorted().toList(),
					departments.get(member.getDepartmentId()), locations.get(member.getLocationId()),
					member.getInvitationExpiresAt(), member.getAcceptedAt(), member.getCreatedAt()));
		}
		return views;
	}

	private static Specification<InstitutionMembership> matching(MembershipStatus status, InstitutionRole role,
			UUID departmentId, UUID locationId) {
		return (root, query, builder) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (status != null) {
				predicates.add(builder.equal(root.get("status"), status));
			}
			else {
				predicates.add(builder.notEqual(root.get("status"), MembershipStatus.REMOVED));
			}
			if (departmentId != null) {
				predicates.add(builder.equal(root.get("departmentId"), departmentId));
			}
			if (locationId != null) {
				predicates.add(builder.equal(root.get("locationId"), locationId));
			}
			if (role != null) {
				Subquery<UUID> holders = query.subquery(UUID.class);
				Root<MembershipRoleAssignment> assignment = holders.from(MembershipRoleAssignment.class);
				holders.select(assignment.get("membershipId"))
					.where(builder.equal(assignment.get("role"), role), builder.isNull(assignment.get("revokedAt")));
				predicates.add(root.get("id").in(holders));
			}
			return builder.and(predicates.toArray(Predicate[]::new));
		};
	}

	/**
	 * A member as shown to someone managing the institution's people.
	 *
	 * @param id the membership id, which identifies the member in this institution's URLs
	 * @param department where they are placed, or {@code null}
	 * @param location where they are placed, or {@code null}
	 * @param invitationExpiresAt set only while the person has been invited and not yet accepted
	 */
	record MemberView(UUID id, UUID userId, String email, String displayName, MembershipStatus status,
			List<String> roles, UnitRef department, UnitRef location, Instant invitationExpiresAt, Instant acceptedAt,
			Instant createdAt) {
	}

}
