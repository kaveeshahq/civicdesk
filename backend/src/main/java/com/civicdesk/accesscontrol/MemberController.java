package com.civicdesk.accesscontrol;

import java.util.Set;
import java.util.UUID;

import com.civicdesk.accesscontrol.InvitationService.Invitation;
import com.civicdesk.accesscontrol.InvitationService.IssuedInvitation;
import com.civicdesk.accesscontrol.MemberService.MemberView;
import com.civicdesk.shared.security.AuthenticatedUser;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The people of the institution named in the URL, as managed by its own administrators.
 *
 * <p>By the time a method here runs, the security filter has already confirmed that the
 * caller is an active member of that institution. The annotations below then decide what
 * this member may do: some roles may see who the members are, only Institution
 * Administrators may change anything.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/members")
@Tag(name = "Members", description = "The people of an institution, their roles and where they are placed")
class MemberController {

	private static final String VIEW = "hasAuthority('" + Authorities.INSTITUTION_MEMBER_VIEW + "')";

	private static final String MANAGE = "hasAuthority('" + Authorities.INSTITUTION_MEMBER_MANAGE + "')";

	private final MemberService members;

	private final InvitationService invitations;

	MemberController(MemberService members, InvitationService invitations) {
		this.members = members;
		this.invitations = invitations;
	}

	@GetMapping
	@PreAuthorize(VIEW)
	@Operation(summary = "List members. Removed members are left out unless status=REMOVED is asked for.")
	public PagedModel<MemberView> list(@RequestParam(required = false) MembershipStatus status,
			@RequestParam(required = false) InstitutionRole role, @RequestParam(required = false) UUID departmentId,
			@RequestParam(required = false) UUID locationId,
			@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.ASC) Pageable pageable) {
		return new PagedModel<>(this.members.search(status, role, departmentId, locationId, pageable));
	}

	@GetMapping("/{membershipId}")
	@PreAuthorize(VIEW)
	@Operation(summary = "Get one member.")
	public MemberView get(@PathVariable UUID membershipId) {
		return this.members.get(membershipId);
	}

	@PostMapping("/invitations")
	@PreAuthorize(MANAGE)
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Invite a person to the institution with one or more roles. Returns the one-time"
			+ " invitation token to pass on to them. Inviting someone who has not accepted yet, or who was"
			+ " removed, issues a new token and cancels any old one.")
	public IssuedInvitation invite(@PathVariable UUID institutionId, @Valid @RequestBody InviteMemberRequest request,
			@AuthenticationPrincipal AuthenticatedUser user) {
		return this.invitations.invite(institutionId, new Invitation(request.email(), request.displayName(),
				request.roles(), request.departmentId(), request.locationId()), user.userId());
	}

	@PutMapping("/{membershipId}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Set a member's roles, department and location. Whatever is left out is cleared.")
	public MemberView update(@PathVariable UUID membershipId, @Valid @RequestBody UpdateMemberRequest request,
			@AuthenticationPrincipal AuthenticatedUser user,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.members.update(membershipId, request.roles(), request.departmentId(), request.locationId(),
				user.userId(), access.membershipId());
	}

	@PostMapping("/{membershipId}/suspend")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Bar a member from the institution until they are reinstated.")
	public MemberView suspend(@PathVariable UUID membershipId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.members.suspend(membershipId, access.membershipId());
	}

	@PostMapping("/{membershipId}/reinstate")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Let a suspended member back in.")
	public MemberView reinstate(@PathVariable UUID membershipId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.members.reinstate(membershipId, access.membershipId());
	}

	@PostMapping("/{membershipId}/remove")
	@PreAuthorize(MANAGE)
	@Operation(summary = "End a membership and withdraw its roles. Cancels a pending invitation. The record is"
			+ " kept, and the person can be invited again later.")
	public MemberView remove(@PathVariable UUID membershipId, @AuthenticationPrincipal AuthenticatedUser user,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.members.remove(membershipId, user.userId(), access.membershipId());
	}

	/**
	 * @param displayName used only if the person has no account yet
	 * @param roles at least one
	 */
	record InviteMemberRequest(@NotBlank @Email @Size(max = 254) String email,
			@NotBlank @Size(max = 150) String displayName, @NotEmpty Set<InstitutionRole> roles, UUID departmentId,
			UUID locationId) {
	}

	/** @param roles at least one; a member who should have no access is suspended or removed instead */
	record UpdateMemberRequest(@NotEmpty Set<InstitutionRole> roles, UUID departmentId, UUID locationId) {
	}

}
