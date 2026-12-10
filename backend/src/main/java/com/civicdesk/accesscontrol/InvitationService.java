package com.civicdesk.accesscontrol;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.civicdesk.identity.UserAccounts;
import com.civicdesk.identity.UserRef;
import com.civicdesk.institution.InstitutionDirectory;
import com.civicdesk.institution.InstitutionRef;
import com.civicdesk.institution.InstitutionStatus;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.UnauthenticatedException;
import com.civicdesk.shared.security.AuthenticatedUser;
import com.civicdesk.shared.security.InstitutionAccessResolver;
import com.civicdesk.shared.tenancy.InstitutionContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * How people come to belong to an institution: someone with the authority to do so invites
 * them by email, and they accept through a one-time link, choosing their own password.
 *
 * <p>Each operation picks the institution first and then runs one transaction inside it,
 * because memberships are institution-owned data and can only be written with the
 * institution set.
 */
@Service
class InvitationService {

	static final Duration INVITATION_VALIDITY = Duration.ofDays(7);

	/** An invitation can be issued for an institution being set up, or one in use. */
	private static final Set<InstitutionStatus> OPEN_FOR_INVITATIONS = Set.of(InstitutionStatus.PENDING,
			InstitutionStatus.ACTIVE);

	private final InstitutionMembershipRepository memberships;

	private final MembershipRoles membershipRoles;

	private final MemberPlacement placement;

	private final InstitutionDirectory institutions;

	private final UserAccounts accounts;

	private final TransactionTemplate transactionTemplate;

	InvitationService(InstitutionMembershipRepository memberships, MembershipRoles membershipRoles,
			MemberPlacement placement, InstitutionDirectory institutions, UserAccounts accounts,
			TransactionTemplate transactionTemplate) {
		this.memberships = memberships;
		this.membershipRoles = membershipRoles;
		this.placement = placement;
		this.institutions = institutions;
		this.accounts = accounts;
		this.transactionTemplate = transactionTemplate;
	}

	/**
	 * Invites a person to an institution. If they have no account yet, one is created
	 * without a password. Inviting someone who is still waiting to accept, or who was removed
	 * earlier, issues a fresh link, cancels any old one, and sets their roles and placement to
	 * what this invitation says.
	 * @param actorId the signed-in user issuing the invitation
	 */
	IssuedInvitation invite(UUID institutionId, Invitation invitation, UUID actorId) {
		InstitutionRef institution = this.institutions.findById(institutionId)
			.orElseThrow(InstitutionAccessResolver::unknownInstitution);
		if (!OPEN_FOR_INVITATIONS.contains(institution.status())) {
			throw new ConflictException("institution.not-open-for-invitations",
					"People cannot be invited to an institution that is " + institution.status() + ".");
		}
		return InstitutionContext.call(institutionId,
				() -> this.transactionTemplate.execute((status) -> issue(institutionId, invitation, actorId)));
	}

	private IssuedInvitation issue(UUID institutionId, Invitation invitation, UUID actorId) {
		this.placement.requireUsableDepartment(invitation.departmentId());
		this.placement.requireUsableLocation(invitation.locationId());

		UserRef account = this.accounts.findByEmail(invitation.email()).orElse(null);
		if (account != null && this.accounts.isPlatformAdministrator(account.id())) {
			throw new ConflictException("membership.platform-administrator-not-allowed",
					"A Platform Administrator cannot be a member of an institution.");
		}
		if (account == null) {
			account = this.accounts.createInvited(invitation.email(), invitation.displayName());
		}

		InvitationToken token = InvitationToken.generate(institutionId);
		Instant expiresAt = now().plus(INVITATION_VALIDITY);
		InstitutionMembership membership = this.memberships.findByUserId(account.id()).orElse(null);
		if (membership == null) {
			membership = this.memberships.saveAndFlush(InstitutionMembership.invite(account.id(), token.hash(), expiresAt));
		}
		else if (membership.canBeInvited()) {
			membership.inviteAgain(token.hash(), expiresAt);
		}
		else {
			throw new ConflictException("membership.already-exists",
					account.email() + " is already a member of this institution.");
		}
		membership.placeIn(invitation.departmentId(), invitation.locationId());
		this.membershipRoles.replace(membership.getId(), invitation.roles(), actorId);
		return new IssuedInvitation(membership.getId(), account.email(),
				invitation.roles().stream().map(Enum::name).sorted().toList(), token.value(), expiresAt);
	}

	/** What an invitation link is for, so the person opening it can see before accepting. */
	InvitationPreview preview(String tokenValue) {
		InvitationToken token = InvitationToken.parse(tokenValue).orElseThrow(InvitationService::invalid);
		return InstitutionContext.call(token.institutionId(), () -> this.transactionTemplate.execute((status) -> {
			Pending pending = find(token);
			return new InvitationPreview(pending.institution().name(), pending.account().email(),
					pending.account().displayName(), !pending.account().hasPassword(),
					pending.membership().getInvitationExpiresAt());
		}));
	}

	/**
	 * Accepts an invitation.
	 *
	 * <p>Someone new sets their password here, and that is all the proof needed: the link was
	 * made for them. Someone who already has an account must be signed in to it, because for
	 * them the link alone must not be enough to join an institution in their name.
	 * @param password required for a new account, ignored otherwise
	 * @param signedIn whoever is signed in on this request, or {@code null}
	 */
	AcceptedInvitation accept(String tokenValue, String password, AuthenticatedUser signedIn) {
		InvitationToken token = InvitationToken.parse(tokenValue).orElseThrow(InvitationService::invalid);
		return InstitutionContext.call(token.institutionId(), () -> this.transactionTemplate.execute((status) -> {
			Pending pending = find(token);
			UserRef account = pending.account();
			if (account.hasPassword()) {
				if (signedIn == null || !signedIn.userId().equals(account.id())) {
					throw new UnauthenticatedException("invitation.sign-in-required",
							"Sign in to the account this invitation was sent to, then accept it.");
				}
			}
			else {
				if (password == null) {
					throw new InvalidRequestException("invitation.password-required",
							"Choose a password to finish setting up your account.");
				}
				this.accounts.setInitialPassword(account.id(), password);
			}
			pending.membership().accept(now());
			return new AcceptedInvitation(token.institutionId(), pending.institution().name(), account.email());
		}));
	}

	/**
	 * Finds what a token refers to, or fails with one answer whatever the reason: wrong
	 * token, already used, expired, cancelled, institution closed or account disabled.
	 */
	private Pending find(InvitationToken token) {
		InstitutionMembership membership = this.memberships.findByInvitationTokenHash(token.hash())
			.filter((candidate) -> candidate.hasUsableInvitation(now()))
			.orElseThrow(InvitationService::invalid);
		InstitutionRef institution = this.institutions.findById(token.institutionId())
			.filter((candidate) -> OPEN_FOR_INVITATIONS.contains(candidate.status()))
			.orElseThrow(InvitationService::invalid);
		UserRef account = this.accounts.findById(membership.getUserId())
			.filter(UserRef::enabled)
			.orElseThrow(InvitationService::invalid);
		return new Pending(membership, institution, account);
	}

	private static InvalidRequestException invalid() {
		return new InvalidRequestException("invitation.invalid", "This invitation link is not valid or has expired.");
	}

	private static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}

	private record Pending(InstitutionMembership membership, InstitutionRef institution, UserRef account) {
	}

	/**
	 * Who is being invited, and as what.
	 *
	 * @param displayName used only if the person has no account yet
	 * @param departmentId the department to place them in, or {@code null}
	 * @param locationId the location to place them at, or {@code null}
	 */
	record Invitation(String email, String displayName, Set<InstitutionRole> roles, UUID departmentId,
			UUID locationId) {

		static Invitation administrator(String email, String displayName) {
			return new Invitation(email, displayName, Set.of(InstitutionRole.INSTITUTION_ADMIN), null, null);
		}

	}

	/**
	 * @param token the secret to put in the invitation link; this is the only time it is
	 * available, since only its hash is stored
	 */
	record IssuedInvitation(UUID membershipId, String email, List<String> roles, String token,
			Instant expiresAt) {

		@Override
		public String toString() {
			return "IssuedInvitation[membershipId=" + this.membershipId + ", token=<hidden>]";
		}

	}

	record InvitationPreview(String institutionName, String email, String displayName, boolean passwordRequired,
			Instant expiresAt) {
	}

	record AcceptedInvitation(UUID institutionId, String institutionName, String email) {
	}

}
