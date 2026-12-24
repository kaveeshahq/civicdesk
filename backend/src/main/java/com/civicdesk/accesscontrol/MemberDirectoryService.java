package com.civicdesk.accesscontrol;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import com.civicdesk.identity.UserAccounts;
import com.civicdesk.identity.UserRef;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class MemberDirectoryService implements MemberDirectory {

	private final InstitutionMembershipRepository memberships;

	private final MembershipRoles membershipRoles;

	private final UserAccounts accounts;

	MemberDirectoryService(InstitutionMembershipRepository memberships, MembershipRoles membershipRoles,
			UserAccounts accounts) {
		this.memberships = memberships;
		this.membershipRoles = membershipRoles;
		this.accounts = accounts;
	}

	@Override
	public Optional<MemberRef> find(UUID membershipId) {
		return Optional.ofNullable(findByIds(List.of(membershipId)).get(membershipId));
	}

	@Override
	public Map<UUID, MemberRef> findByIds(Collection<UUID> membershipIds) {
		return describe(this.memberships.findAllById(membershipIds));
	}

	@Override
	public List<MemberRef> findActiveInDepartment(UUID departmentId) {
		return List.copyOf(
				describe(this.memberships.findByDepartmentIdAndStatus(departmentId, MembershipStatus.ACTIVE)).values());
	}

	@Override
	public List<MemberRef> findActiveHolding(String permission) {
		return holders(Arrays.stream(InstitutionRole.values())
			.filter((role) -> role.permissions().contains(permission))
			.toList());
	}

	@Override
	public List<MemberRef> findActiveWithRole(InstitutionRole... roles) {
		return holders(List.of(roles));
	}

	private List<MemberRef> holders(Collection<InstitutionRole> roles) {
		if (roles.isEmpty()) {
			return List.of();
		}
		return List.copyOf(describe(this.memberships.findActiveHolding(roles)).values());
	}

	private Map<UUID, MemberRef> describe(List<InstitutionMembership> found) {
		Map<UUID, UserRef> users = this.accounts
			.findByIds(found.stream().map(InstitutionMembership::getUserId).toList());
		Map<UUID, Set<InstitutionRole>> roles = this.membershipRoles
			.currentRolesOf(found.stream().map(InstitutionMembership::getId).toList());

		Map<UUID, MemberRef> members = new HashMap<>();
		for (InstitutionMembership membership : found) {
			Set<String> permissions = new TreeSet<>();
			roles.getOrDefault(membership.getId(), Set.of()).forEach((role) -> permissions.addAll(role.permissions()));
			members.put(membership.getId(), new MemberRef(membership.getId(), membership.getUserId(),
					users.get(membership.getUserId()).displayName(),
					membership.getStatus() == MembershipStatus.ACTIVE, permissions));
		}
		return members;
	}

}
