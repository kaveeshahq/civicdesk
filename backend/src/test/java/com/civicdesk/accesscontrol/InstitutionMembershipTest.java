package com.civicdesk.accesscontrol;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.security.Authorities;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class InstitutionMembershipTest {

	private static final Instant NOW = Instant.parse("2026-12-10T08:00:00Z");

	private static final Instant EXPIRY = NOW.plus(Duration.ofDays(7));

	private static InstitutionMembership invited() {
		return InstitutionMembership.invite(UUID.randomUUID(), "hash-1", EXPIRY);
	}

	@Test
	void anInvitedPersonIsNotYetAnActiveMember() {
		assertThat(invited().getStatus()).isEqualTo(MembershipStatus.INVITED);
	}

	@Test
	void acceptingMakesThePersonActiveAndUsesUpTheInvitation() {
		InstitutionMembership membership = invited();

		membership.accept(NOW);

		assertThat(membership.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
		assertThat(membership.hasUsableInvitation(NOW)).isFalse();
		assertThatIllegalStateException().isThrownBy(() -> membership.accept(NOW));
	}

	@Test
	void anInvitationCannotBeAcceptedOnceItHasExpired() {
		InstitutionMembership membership = invited();

		assertThat(membership.hasUsableInvitation(EXPIRY.minusSeconds(1))).isTrue();
		assertThat(membership.hasUsableInvitation(EXPIRY)).isFalse();
		assertThatIllegalStateException().isThrownBy(() -> membership.accept(EXPIRY.plusSeconds(1)));
		assertThat(membership.getStatus()).isEqualTo(MembershipStatus.INVITED);
	}

	@Test
	void someoneWaitingToAcceptCanBeSentANewInvitation() {
		InstitutionMembership membership = invited();

		membership.inviteAgain("hash-2", EXPIRY.plus(Duration.ofDays(1)));

		assertThat(membership.getStatus()).isEqualTo(MembershipStatus.INVITED);
		assertThat(membership.getInvitationExpiresAt()).isEqualTo(EXPIRY.plus(Duration.ofDays(1)));
	}

	@Test
	void anActiveMemberCannotBeInvitedAgain() {
		InstitutionMembership membership = invited();
		membership.accept(NOW);

		assertThat(membership.canBeInvited()).isFalse();
		assertThatIllegalStateException().isThrownBy(() -> membership.inviteAgain("hash-2", EXPIRY));
		assertThat(membership.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
	}

	// --- roles ------------------------------------------------------------------------------

	@Test
	void onlyTheInstitutionAdministratorCanManagePeopleAndStructure() {
		for (InstitutionRole role : InstitutionRole.values()) {
			boolean isAdministrator = role == InstitutionRole.INSTITUTION_ADMIN;

			assertThat(role.permissions().contains(Authorities.INSTITUTION_MEMBER_MANAGE)).as("%s manages members", role)
				.isEqualTo(isAdministrator);
			assertThat(role.permissions().contains(Authorities.INSTITUTION_STRUCTURE_MANAGE))
				.as("%s manages structure", role)
				.isEqualTo(isAdministrator);
		}
	}

	@Test
	void noInstitutionRoleCarriesAPlatformPermission() {
		for (InstitutionRole role : InstitutionRole.values()) {
			assertThat(role.permissions()).as("%s", role)
				.isNotEmpty()
				.allMatch((permission) -> permission.startsWith("institution."));
		}
	}

}
