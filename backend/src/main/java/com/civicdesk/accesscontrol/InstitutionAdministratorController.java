package com.civicdesk.accesscontrol;

import java.util.UUID;

import com.civicdesk.accesscontrol.InvitationService.Invitation;
import com.civicdesk.accesscontrol.InvitationService.IssuedInvitation;
import com.civicdesk.shared.security.AuthenticatedUser;
import com.civicdesk.shared.security.Authorities;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The one thing a Platform Administrator does that reaches into an institution: naming the
 * person who will run it. From then on the institution manages its own people.
 */
@RestController
@PreAuthorize("hasAuthority('" + Authorities.PLATFORM_INSTITUTION_MANAGE + "')")
@Tag(name = "Institutions")
class InstitutionAdministratorController {

	private final InvitationService invitations;

	InstitutionAdministratorController(InvitationService invitations) {
		this.invitations = invitations;
	}

	@PostMapping("/api/v1/platform/institutions/{institutionId}/administrators")
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Invite a person to be an Institution Administrator. Returns the one-time invitation"
			+ " token to pass on to them. Calling it again for someone who has not accepted yet issues a new"
			+ " token and cancels the old one.")
	public IssuedInvitation inviteAdministrator(@PathVariable UUID institutionId,
			@Valid @RequestBody InviteAdministratorRequest request, @AuthenticationPrincipal AuthenticatedUser user) {
		return this.invitations.invite(institutionId, Invitation.administrator(request.email(), request.displayName()),
				user.userId());
	}

	/** @param displayName used only if the person has no account yet */
	record InviteAdministratorRequest(@NotBlank @Email @Size(max = 254) String email,
			@NotBlank @Size(max = 150) String displayName) {
	}

}
