package com.civicdesk.accesscontrol;

import com.civicdesk.accesscontrol.InvitationService.AcceptedInvitation;
import com.civicdesk.accesscontrol.InvitationService.InvitationPreview;
import com.civicdesk.identity.UserAccounts;
import com.civicdesk.shared.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What the holder of an invitation link can do with it. These endpoints are open to people
 * who are not signed in, since a new person has no account to sign in to yet. The token goes
 * in the request body, never in the URL, so it does not end up in server logs.
 */
@RestController
@RequestMapping("/api/v1/invitations")
@Tag(name = "Invitations", description = "Accepting an invitation to join an institution")
class InvitationController {

	private final InvitationService invitations;

	InvitationController(InvitationService invitations) {
		this.invitations = invitations;
	}

	@PostMapping("/lookup")
	@Operation(summary = "Show what an invitation is for, before accepting it.")
	public InvitationPreview lookup(@Valid @RequestBody LookupRequest request) {
		return this.invitations.preview(request.token());
	}

	@PostMapping("/accept")
	@Operation(summary = "Accept an invitation. A new person sets their password here; someone who already has"
			+ " an account must be signed in to it instead.")
	public AcceptedInvitation accept(@Valid @RequestBody AcceptRequest request,
			@AuthenticationPrincipal AuthenticatedUser signedIn) {
		return this.invitations.accept(request.token(), request.password(), signedIn);
	}

	record LookupRequest(@NotBlank @Size(max = 200) String token) {

		@Override
		public String toString() {
			return "LookupRequest[token=<hidden>]";
		}

	}

	record AcceptRequest(@NotBlank @Size(max = 200) String token,
			@Size(min = UserAccounts.MINIMUM_PASSWORD_LENGTH, max = UserAccounts.MAXIMUM_PASSWORD_LENGTH) String password) {

		@Override
		public String toString() {
			return "AcceptRequest[token=<hidden>, password=<hidden>]";
		}

	}

}
