package com.civicdesk.accesscontrol;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.security.Authorities;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

	// --- suspending, reinstating, removing --------------------------------------------------

	private static InstitutionMembership active() {
		InstitutionMembership membership = invited();
		membership.accept(NOW);
		return membership;
	}

	@Test
	void onlyAWorkingMemberCanBeSuspendedAndOnlyASuspendedOneReinstated() {
		InstitutionMembership membership = active();

		assertThatThrownBy(membership::reinstate).isInstanceOf(ConflictException.class);
		membership.suspend();
		assertThat(membership.getStatus()).isEqualTo(MembershipStatus.SUSPENDED);
		assertThatThrownBy(membership::suspend).isInstanceOfSatisfying(ConflictException.class,
				(ex) -> assertThat(ex.code()).isEqualTo("membership.invalid-status-transition"));
		membership.reinstate();
		assertThat(membership.getStatus()).isEqualTo(MembershipStatus.ACTIVE);

		assertThatThrownBy(() -> invited().suspend()).isInstanceOf(ConflictException.class);
	}

	@Test
	void removingEndsTheMembershipCancelsAnyInvitationAndClearsThePlacement() {
		InstitutionMembership waiting = invited();
		waiting.placeIn(UUID.randomUUID(), UUID.randomUUID());

		waiting.remove();

		assertThat(waiting.getStatus()).isEqualTo(MembershipStatus.REMOVED);
		assertThat(waiting.hasUsableInvitation(NOW)).isFalse();
		assertThat(waiting.getDepartmentId()).isNull();
		assertThat(waiting.getLocationId()).isNull();
		assertThatThrownBy(waiting::remove).isInstanceOf(ConflictException.class);
	}

	@Test
	void aRemovedMemberCanBeInvitedBack() {
		InstitutionMembership membership = active();
		membership.remove();

		membership.inviteAgain("hash-2", EXPIRY);

		assertThat(membership.getStatus()).isEqualTo(MembershipStatus.INVITED);
		assertThat(membership.hasUsableInvitation(NOW)).isTrue();
		assertThat(membership.getAcceptedAt()).isNull();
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
	void everyoneSeesTheEquipmentTheyHoldAndOnlyDepartmentManagersTheirDepartments() {
		for (InstitutionRole role : InstitutionRole.values()) {
			assertThat(role.permissions()).as("%s", role).contains(Authorities.INSTITUTION_ASSET_VIEW_OWN);
			assertThat(role.permissions().contains(Authorities.INSTITUTION_ASSET_VIEW_DEPARTMENT))
				.as("%s sees its department's equipment", role)
				.isEqualTo(role == InstitutionRole.DEPARTMENT_MANAGER);
		}
	}

	@Test
	void everyoneSeesWhatIsDisruptedAndOnlyItStaffAndTheAdministratorHandleIncidents() {
		for (InstitutionRole role : InstitutionRole.values()) {
			boolean handles = role == InstitutionRole.IT_OFFICER || role == InstitutionRole.INSTITUTION_ADMIN;

			assertThat(role.permissions()).as("%s", role).contains(Authorities.INSTITUTION_INCIDENT_VIEW_CURRENT);
			assertThat(role.permissions().contains(Authorities.INSTITUTION_INCIDENT_VIEW)).as("%s sees incidents", role)
				.isEqualTo(handles);
			assertThat(role.permissions().contains(Authorities.INSTITUTION_INCIDENT_MANAGE))
				.as("%s handles incidents", role)
				.isEqualTo(handles);
		}
	}

	@Test
	void onlyItStaffAndTheAdministratorSeeProblemsAndWorkOnThem() {
		for (InstitutionRole role : InstitutionRole.values()) {
			boolean handles = role == InstitutionRole.IT_OFFICER || role == InstitutionRole.INSTITUTION_ADMIN;

			assertThat(role.permissions().contains(Authorities.INSTITUTION_PROBLEM_VIEW)).as("%s sees problems", role)
				.isEqualTo(handles);
			assertThat(role.permissions().contains(Authorities.INSTITUTION_PROBLEM_MANAGE))
				.as("%s works on problems", role)
				.isEqualTo(handles);
		}
	}

	@Test
	void procurementRequestsAreWrittenByThoseWhoRunThingsAndLookedAfterByItStaffAndStoreKeepers() {
		Set<InstitutionRole> looksAfter = Set.of(InstitutionRole.INSTITUTION_ADMIN, InstitutionRole.IT_OFFICER,
				InstitutionRole.ASSET_MANAGER);
		for (InstitutionRole role : InstitutionRole.values()) {
			assertThat(role.permissions().contains(Authorities.INSTITUTION_PROCUREMENT_REQUEST))
				.as("%s writes procurement requests", role)
				.isEqualTo(role != InstitutionRole.STAFF);
			assertThat(role.permissions().contains(Authorities.INSTITUTION_PROCUREMENT_MANAGE))
				.as("%s sees every request and works on any", role)
				.isEqualTo(looksAfter.contains(role));
			// Only someone who does not see everything needs to be told to see their department's.
			assertThat(role.permissions().contains(Authorities.INSTITUTION_PROCUREMENT_VIEW_DEPARTMENT))
				.as("%s sees the requests of their department", role)
				.isEqualTo(role == InstitutionRole.DEPARTMENT_MANAGER);
		}
	}

	@Test
	void reportsAreOpenToEveryoneWhoSeesMoreThanTheirOwnRecords() {
		for (InstitutionRole role : InstitutionRole.values()) {
			// Ordinary staff see their own cases and equipment; there is nothing to add up for them.
			assertThat(role.permissions().contains(Authorities.INSTITUTION_REPORT_VIEW))
				.as("%s opens the reports", role)
				.isEqualTo(role != InstitutionRole.STAFF);
		}
	}

	@Test
	void theAuditLogIsForTheAdministratorAlone() {
		for (InstitutionRole role : InstitutionRole.values()) {
			// It tells of every record and every person, so it is not for those who see a part.
			assertThat(role.permissions().contains(Authorities.INSTITUTION_AUDIT_VIEW))
				.as("%s reads the audit log", role)
				.isEqualTo(role == InstitutionRole.INSTITUTION_ADMIN);
		}
	}

	@Test
	void procurementRequestsAreApprovedByDepartmentManagersAndFinallyByTheAdministrator() {
		for (InstitutionRole role : InstitutionRole.values()) {
			assertThat(role.permissions().contains(Authorities.INSTITUTION_PROCUREMENT_APPROVE_DEPARTMENT))
				.as("%s approves for their department", role)
				.isEqualTo(role == InstitutionRole.DEPARTMENT_MANAGER);
			// Looking after procurement is not deciding it: IT staff and store keepers do not approve.
			assertThat(role.permissions().contains(Authorities.INSTITUTION_PROCUREMENT_APPROVE))
				.as("%s gives final approvals", role)
				.isEqualTo(role == InstitutionRole.INSTITUTION_ADMIN);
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
