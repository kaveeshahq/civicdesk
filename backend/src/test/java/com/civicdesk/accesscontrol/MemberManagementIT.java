package com.civicdesk.accesscontrol;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.Institution;
import com.civicdesk.TestInstitutions.JoinedMember;
import com.civicdesk.TestSessions;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import static com.civicdesk.TestCsrf.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * An Institution Administrator managing the people of their institution, end to end. Two
 * institutions exist in every test, so each one doubles as a check that they stay apart.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class MemberManagementIT {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private Institution a;

	private Institution b;

	@BeforeEach
	void twoActiveInstitutions() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
	}

	private static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	private static String members(Institution institution) {
		return base(institution) + "/members";
	}

	private ResultActions as(MockHttpSession session, MockHttpServletRequestBuilder request) throws Exception {
		return this.mockMvc.perform(request.session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	private ResultActions asAdminOf(Institution institution, MockHttpServletRequestBuilder request) throws Exception {
		return as(institution.administrator().session(), request);
	}

	private String create(Institution institution, String kind, String body) throws Exception {
		String response = asAdminOf(institution, post(base(institution) + "/" + kind).content(body))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(response, "$.id");
	}

	private String department(Institution institution, String code) throws Exception {
		return create(institution, "departments", "{\"code\": \"%s\", \"name\": \"Department %s\"}".formatted(code, code));
	}

	private String location(Institution institution, String code) throws Exception {
		return create(institution, "locations",
				"{\"code\": \"%s\", \"name\": \"Location %s\", \"type\": \"CENTRE\"}".formatted(code, code));
	}

	private UUID administratorMembership(Institution institution) throws Exception {
		String response = asAdminOf(institution, get(base(institution) + "/membership")).andReturn()
			.getResponse()
			.getContentAsString();
		return UUID.fromString(JsonPath.read(response, "$.membershipId"));
	}

	private ResultActions update(Institution institution, UUID membershipId, String body) throws Exception {
		return asAdminOf(institution, put(members(institution) + "/" + membershipId).content(body));
	}

	private ResultActions enter(Institution institution, MockHttpSession session) throws Exception {
		return this.mockMvc.perform(get(base(institution) + "/membership").session(session));
	}

	// --- inviting staff ---------------------------------------------------------------------

	@Test
	void anAdministratorInvitesStaffWithRolesAndAPlacement() throws Exception {
		String it = department(this.a, "IT");
		String polonnaruwa = location(this.a, "CENTRE-POLONNARUWA");
		String email = TestInstitutions.uniqueEmail();

		String invited = TestInstitutions
			.inviteMemberRequest(this.mockMvc, this.a, email, it, polonnaruwa, "IT_OFFICER", "STAFF")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.email").value(email))
			.andExpect(jsonPath("$.roles", contains("IT_OFFICER", "STAFF")))
			.andExpect(jsonPath("$.token").isNotEmpty())
			.andReturn()
			.getResponse()
			.getContentAsString();
		String membershipId = JsonPath.read(invited, "$.membershipId");

		// Listed straight away as invited, with everything the administrator chose.
		asAdminOf(this.a, get(members(this.a) + "/" + membershipId)).andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value(email))
			.andExpect(jsonPath("$.displayName").value("Invited Person"))
			.andExpect(jsonPath("$.status").value("INVITED"))
			.andExpect(jsonPath("$.roles", contains("IT_OFFICER", "STAFF")))
			.andExpect(jsonPath("$.department.code").value("IT"))
			.andExpect(jsonPath("$.location.code").value("CENTRE-POLONNARUWA"))
			.andExpect(jsonPath("$.invitationExpiresAt").isNotEmpty());

		TestInstitutions.accept(this.mockMvc, JsonPath.read(invited, "$.token"), TestInstitutions.MEMBER_PASSWORD)
			.andExpect(status().isOk());

		asAdminOf(this.a, get(members(this.a) + "/" + membershipId)).andExpect(jsonPath("$.status").value("ACTIVE"))
			.andExpect(jsonPath("$.acceptedAt").isNotEmpty())
			.andExpect(jsonPath("$.invitationExpiresAt").doesNotExist());
		// The new member can sign in and enter, with exactly the permissions of their roles.
		enter(this.a, TestSessions.signIn(this.mockMvc, email, TestInstitutions.MEMBER_PASSWORD))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.roles", containsInAnyOrder("IT_OFFICER", "STAFF")))
			.andExpect(jsonPath("$.permissions",
					hasItems("institution.member.view", "institution.structure.view")))
			.andExpect(jsonPath("$.permissions", not(hasItem("institution.member.manage"))));
	}

	@Test
	void anInvitationMustNameAtLeastOneKnownRole() throws Exception {
		String invitations = members(this.a) + "/invitations";
		String email = TestInstitutions.uniqueEmail();

		asAdminOf(this.a, post(invitations)
			.content("{\"email\": \"%s\", \"displayName\": \"Someone\", \"roles\": []}".formatted(email)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("roles"));
		asAdminOf(this.a, post(invitations)
			.content("{\"email\": \"%s\", \"displayName\": \"Someone\"}".formatted(email)))
			.andExpect(status().isBadRequest());
		asAdminOf(this.a, post(invitations)
			.content("{\"email\": \"%s\", \"displayName\": \"Someone\", \"roles\": [\"EMPEROR\"]}".formatted(email)))
			.andExpect(status().isBadRequest());
		asAdminOf(this.a, post(invitations)
			.content("{\"email\": \"not-an-email\", \"displayName\": \"Someone\", \"roles\": [\"STAFF\"]}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("email"));
	}

	@Test
	void aMemberCanOnlyBePlacedInTheirOwnInstitutionsActiveDepartmentsAndLocations() throws Exception {
		String foreignDepartment = department(this.b, "IT");
		String foreignLocation = location(this.b, "HQ");
		String retired = department(this.a, "OLD");
		asAdminOf(this.a, post(base(this.a) + "/departments/" + retired + "/deactivate")).andExpect(status().isOk());

		// Another institution's department or location does not exist as far as A can tell.
		TestInstitutions
			.inviteMemberRequest(this.mockMvc, this.a, TestInstitutions.uniqueEmail(), foreignDepartment, null, "STAFF")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("department.not-found"));
		TestInstitutions
			.inviteMemberRequest(this.mockMvc, this.a, TestInstitutions.uniqueEmail(), null, foreignLocation, "STAFF")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("location.not-found"));
		TestInstitutions
			.inviteMemberRequest(this.mockMvc, this.a, TestInstitutions.uniqueEmail(), retired, null, "STAFF")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("department.inactive"));

		JoinedMember member = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		update(this.a, member.membershipId(),
				"{\"roles\": [\"STAFF\"], \"departmentId\": \"%s\"}".formatted(foreignDepartment))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("department.not-found"));

		// The database refuses it too, even for SQL that skips the application's check.
		assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
				() -> this.jdbcTemplate.update("UPDATE institution_membership SET department_id = ? WHERE id = ?",
						UUID.fromString(foreignDepartment), member.membershipId())))
			.rootCause()
			.hasMessageContaining("fk_membership_department");
	}

	@Test
	void aPlatformAdministratorCannotBeInvitedByAnInstitutionEither() throws Exception {
		TestInstitutions
			.inviteMemberRequest(this.mockMvc, this.a, PostgresTestDatabase.ADMIN_EMAIL, null, null, "STAFF")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("membership.platform-administrator-not-allowed"));
	}

	// --- changing roles and placement -------------------------------------------------------

	@Test
	void rolesAndPlacementCanBeChangedAndTakeEffectImmediately() throws Exception {
		String finance = department(this.a, "FIN");
		String headOffice = location(this.a, "HQ");
		JoinedMember member = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		enter(this.a, member.session()).andExpect(jsonPath("$.permissions", hasItem("institution.structure.view")))
			.andExpect(jsonPath("$.permissions", not(hasItem("institution.member.view"))));

		update(this.a, member.membershipId(), """
				{"roles": ["DEPARTMENT_MANAGER", "STAFF"], "departmentId": "%s", "locationId": "%s"}
				""".formatted(finance, headOffice)).andExpect(status().isOk())
			.andExpect(jsonPath("$.roles", contains("DEPARTMENT_MANAGER", "STAFF")))
			.andExpect(jsonPath("$.department.code").value("FIN"))
			.andExpect(jsonPath("$.location.code").value("HQ"));

		// The member's very next request already carries the new role's permissions.
		enter(this.a, member.session()).andExpect(jsonPath("$.roles", containsInAnyOrder("DEPARTMENT_MANAGER", "STAFF")))
			.andExpect(jsonPath("$.permissions",
					hasItems("institution.member.view", "institution.structure.view")))
			.andExpect(jsonPath("$.permissions", not(hasItem("institution.member.manage"))));

		// Leaving the placement out clears it.
		update(this.a, member.membershipId(), "{\"roles\": [\"STAFF\"]}").andExpect(status().isOk())
			.andExpect(jsonPath("$.roles", contains("STAFF")))
			.andExpect(jsonPath("$.department").doesNotExist())
			.andExpect(jsonPath("$.location").doesNotExist());
		update(this.a, member.membershipId(), "{\"roles\": []}").andExpect(status().isBadRequest());
	}

	/** A role that is taken away is not erased: who held it, and who withdrew it, stays on record. */
	@Test
	void theHistoryOfWhoHeldWhichRoleIsKept() throws Exception {
		JoinedMember member = TestInstitutions.join(this.mockMvc, this.a, "STAFF", "IT_OFFICER");

		update(this.a, member.membershipId(), "{\"roles\": [\"STAFF\"]}").andExpect(status().isOk());
		update(this.a, member.membershipId(), "{\"roles\": [\"STAFF\", \"IT_OFFICER\"]}").andExpect(status().isOk());

		List<Map<String, Object>> history = TestData.inInstitution(this.transactionTemplate, this.a.id(),
				() -> this.jdbcTemplate.queryForList("""
						SELECT role_code, revoked_at IS NOT NULL AS revoked, revoked_by
						  FROM institution_membership_role
						 WHERE membership_id = ?
						 ORDER BY role_code, created_at
						""", member.membershipId()));
		UUID administrator = TestData.userId(this.jdbcTemplate, this.a.administrator().email());

		assertThat(history).extracting((row) -> row.get("role_code") + ":" + row.get("revoked"))
			.containsExactly("IT_OFFICER:true", "IT_OFFICER:false", "STAFF:false");
		assertThat(history.get(0).get("revoked_by")).isEqualTo(administrator);
	}

	// --- suspending, reinstating, removing --------------------------------------------------

	@Test
	void aSuspendedMemberIsLockedOutUntilReinstated() throws Exception {
		JoinedMember member = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		String path = members(this.a) + "/" + member.membershipId();
		enter(this.a, member.session()).andExpect(status().isOk());

		asAdminOf(this.a, post(path + "/suspend")).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("SUSPENDED"));
		enter(this.a, member.session()).andExpect(status().isNotFound());
		asAdminOf(this.a, post(path + "/suspend")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("membership.invalid-status-transition"));

		asAdminOf(this.a, post(path + "/reinstate")).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("ACTIVE"));
		enter(this.a, member.session()).andExpect(status().isOk());
		asAdminOf(this.a, post(path + "/reinstate")).andExpect(status().isConflict());
	}

	@Test
	void aRemovedMemberLosesTheirRolesAndCanBeInvitedBackWithNewOnes() throws Exception {
		String it = department(this.a, "IT");
		JoinedMember member = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		String path = members(this.a) + "/" + member.membershipId();
		update(this.a, member.membershipId(), "{\"roles\": [\"IT_OFFICER\"], \"departmentId\": \"%s\"}".formatted(it))
			.andExpect(status().isOk());

		asAdminOf(this.a, post(path + "/remove")).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("REMOVED"))
			.andExpect(jsonPath("$.roles", empty()))
			.andExpect(jsonPath("$.department").doesNotExist());
		enter(this.a, member.session()).andExpect(status().isNotFound());
		asAdminOf(this.a, post(path + "/remove")).andExpect(status().isConflict());
		update(this.a, member.membershipId(), "{\"roles\": [\"STAFF\"]}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("membership.removed"));

		// Invited back as ordinary staff: the same person, the same membership, new roles only.
		String invitedBack = TestInstitutions
			.inviteMemberRequest(this.mockMvc, this.a, member.email(), null, null, "STAFF")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.membershipId").value(member.membershipId().toString()))
			.andReturn()
			.getResponse()
			.getContentAsString();
		// They already have an account, so they accept while signed in to it.
		as(member.session(), post("/api/v1/invitations/accept")
			.content("{\"token\": \"%s\"}".formatted(JsonPath.<String>read(invitedBack, "$.token"))))
			.andExpect(status().isOk());

		enter(this.a, member.session()).andExpect(status().isOk()).andExpect(jsonPath("$.roles", contains("STAFF")));
	}

	@Test
	void removingSomeoneWhoHasNotAcceptedCancelsTheirInvitation() throws Exception {
		String invited = TestInstitutions
			.inviteMemberRequest(this.mockMvc, this.a, TestInstitutions.uniqueEmail(), null, null, "STAFF")
			.andReturn()
			.getResponse()
			.getContentAsString();
		String membershipId = JsonPath.read(invited, "$.membershipId");

		asAdminOf(this.a, post(members(this.a) + "/" + membershipId + "/suspend")).andExpect(status().isConflict());
		asAdminOf(this.a, post(members(this.a) + "/" + membershipId + "/remove")).andExpect(status().isOk());

		TestInstitutions.accept(this.mockMvc, JsonPath.read(invited, "$.token"), TestInstitutions.MEMBER_PASSWORD)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("invitation.invalid"));
	}

	// --- an institution always keeps a working administrator --------------------------------

	@Test
	void theOnlyAdministratorCannotGiveUpTheRole() throws Exception {
		UUID own = administratorMembership(this.a);

		update(this.a, own, "{\"roles\": [\"STAFF\"]}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("membership.last-administrator"));

		// Refused means nothing changed: they are still the administrator.
		enter(this.a, this.a.administrator().session())
			.andExpect(jsonPath("$.roles", contains("INSTITUTION_ADMIN")));
	}

	@Test
	void nobodyCanSuspendOrRemoveThemself() throws Exception {
		UUID own = administratorMembership(this.a);

		for (String action : new String[] { "suspend", "remove" }) {
			asAdminOf(this.a, post(members(this.a) + "/" + own + "/" + action)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("membership.cannot-change-own-status"));
		}
		enter(this.a, this.a.administrator().session()).andExpect(status().isOk());
	}

	/** An administrator who has only been invited cannot run the institution yet, so does not count. */
	@Test
	void anAdministratorWhoHasNotAcceptedYetDoesNotCountAsAReplacement() throws Exception {
		UUID own = administratorMembership(this.a);
		TestInstitutions
			.inviteMemberRequest(this.mockMvc, this.a, TestInstitutions.uniqueEmail(), null, null, "INSTITUTION_ADMIN")
			.andExpect(status().isCreated());

		update(this.a, own, "{\"roles\": [\"STAFF\"]}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("membership.last-administrator"));
	}

	@Test
	void withASecondWorkingAdministratorTheFirstCanStepDownOrBeRemoved() throws Exception {
		UUID first = administratorMembership(this.a);
		JoinedMember second = TestInstitutions.join(this.mockMvc, this.a, "INSTITUTION_ADMIN");

		// The first administrator steps down to ordinary staff.
		update(this.a, first, "{\"roles\": [\"STAFF\"]}").andExpect(status().isOk())
			.andExpect(jsonPath("$.roles", contains("STAFF")));
		// Having stepped down, they can no longer manage anyone.
		update(this.a, second.membershipId(), "{\"roles\": [\"STAFF\"]}").andExpect(status().isForbidden());

		// The second administrator is now the only one, and is protected in turn.
		as(second.session(), put(members(this.a) + "/" + second.membershipId()).content("{\"roles\": [\"STAFF\"]}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("membership.last-administrator"));
		// But they can remove the former administrator.
		as(second.session(), post(members(this.a) + "/" + first + "/remove")).andExpect(status().isOk());
		enter(this.a, this.a.administrator().session()).andExpect(status().isNotFound());
	}

	@Test
	void theLastWorkingAdministratorCannotBeSuspendedOrRemovedByAnotherAdministratorWhoThenLeaves() throws Exception {
		UUID first = administratorMembership(this.a);
		JoinedMember second = TestInstitutions.join(this.mockMvc, this.a, "INSTITUTION_ADMIN");

		// Two administrators: one can suspend the other.
		as(second.session(), post(members(this.a) + "/" + first + "/suspend")).andExpect(status().isOk());

		// Now only one works. They cannot be demoted, even by themself.
		as(second.session(), put(members(this.a) + "/" + second.membershipId()).content("{\"roles\": [\"STAFF\"]}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("membership.last-administrator"));
	}

	/**
	 * Two administrators each demote the other in the same instant. Each request, looking
	 * only at what was true when it started, would see the other person still an
	 * administrator and go ahead, leaving nobody. The requests must be made to wait for one
	 * another so that the second sees what the first did.
	 */
	@Test
	void twoAdministratorsCannotDemoteEachOtherAtTheSameMoment() throws Exception {
		for (int round = 0; round < 3; round++) {
			Institution institution = TestInstitutions.createActive(this.mockMvc);
			UUID first = administratorMembership(institution);
			JoinedMember second = TestInstitutions.join(this.mockMvc, institution, "INSTITUTION_ADMIN");
			String demote = "{\"roles\": [\"STAFF\"]}";
			CountDownLatch start = new CountDownLatch(1);

			try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
				Future<Integer> firstDemotesSecond = executor.submit(() -> {
					start.await();
					return as(institution.administrator().session(),
							put(members(institution) + "/" + second.membershipId()).content(demote))
						.andReturn()
						.getResponse()
						.getStatus();
				});
				Future<Integer> secondDemotesFirst = executor.submit(() -> {
					start.await();
					return as(second.session(), put(members(institution) + "/" + first).content(demote)).andReturn()
						.getResponse()
						.getStatus();
				});
				start.countDown();

				// At most one of them can have succeeded.
				assertThat(List.of(firstDemotesSecond.get(), secondDemotesFirst.get())).as("round %d", round)
					.containsOnlyOnce(200);
			}

			Long workingAdministrators = TestData.inInstitution(this.transactionTemplate, institution.id(),
					() -> this.jdbcTemplate.queryForObject("""
							SELECT count(*)
							  FROM institution_membership_role r
							  JOIN institution_membership m ON m.id = r.membership_id
							 WHERE r.role_code = 'INSTITUTION_ADMIN' AND r.revoked_at IS NULL AND m.status = 'ACTIVE'
							""", Long.class));
			assertThat(workingAdministrators).as("round %d", round).isEqualTo(1);
		}
	}

	// --- finding members --------------------------------------------------------------------

	@Test
	void membersCanBeListedAndFiltered() throws Exception {
		String it = department(this.a, "IT");
		JoinedMember officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		JoinedMember staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember leaver = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		update(this.a, officer.membershipId(), "{\"roles\": [\"IT_OFFICER\"], \"departmentId\": \"%s\"}".formatted(it))
			.andExpect(status().isOk());
		asAdminOf(this.a, post(members(this.a) + "/" + staff.membershipId() + "/suspend")).andExpect(status().isOk());
		asAdminOf(this.a, post(members(this.a) + "/" + leaver.membershipId() + "/remove")).andExpect(status().isOk());
		TestInstitutions.join(this.mockMvc, this.b, "STAFF");

		// Everyone still attached to A, oldest first: the administrator, the officer, the suspended member.
		asAdminOf(this.a, get(members(this.a))).andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].email",
					contains(this.a.administrator().email(), officer.email(), staff.email())))
			.andExpect(jsonPath("$.page.totalElements").value(3));
		asAdminOf(this.a, get(members(this.a)).param("status", "REMOVED"))
			.andExpect(jsonPath("$.content[*].email", contains(leaver.email())));
		asAdminOf(this.a, get(members(this.a)).param("status", "SUSPENDED"))
			.andExpect(jsonPath("$.content[*].email", contains(staff.email())));
		asAdminOf(this.a, get(members(this.a)).param("role", "IT_OFFICER"))
			.andExpect(jsonPath("$.content[*].email", contains(officer.email())));
		asAdminOf(this.a, get(members(this.a)).param("departmentId", it))
			.andExpect(jsonPath("$.content[*].email", contains(officer.email())));
		asAdminOf(this.a, get(members(this.a)).param("size", "2").param("sort", "createdAt,desc"))
			.andExpect(jsonPath("$.content", hasSize(2)))
			.andExpect(jsonPath("$.content[0].email").value(staff.email()))
			.andExpect(jsonPath("$.page.totalPages").value(2));
		asAdminOf(this.a, get(members(this.a)).param("sort", "userId")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
	}

	// --- who may do what --------------------------------------------------------------------

	@Test
	void anItOfficerCanSeeMembersButNotManageThemAndOrdinaryStaffCanDoNeither() throws Exception {
		JoinedMember officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		JoinedMember staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		String invitation = "{\"email\": \"%s\", \"displayName\": \"Friend\", \"roles\": [\"INSTITUTION_ADMIN\"]}"
			.formatted(TestInstitutions.uniqueEmail());
		String promoteMyself = "{\"roles\": [\"INSTITUTION_ADMIN\"]}";

		as(officer.session(), get(members(this.a))).andExpect(status().isOk());
		as(officer.session(), get(members(this.a) + "/" + staff.membershipId())).andExpect(status().isOk());
		as(officer.session(), post(members(this.a) + "/invitations").content(invitation))
			.andExpect(status().isForbidden());
		as(officer.session(), put(members(this.a) + "/" + officer.membershipId()).content(promoteMyself))
			.andExpect(status().isForbidden());
		as(officer.session(), post(members(this.a) + "/" + staff.membershipId() + "/remove"))
			.andExpect(status().isForbidden());

		as(staff.session(), get(members(this.a))).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.forbidden"));
		as(staff.session(), put(members(this.a) + "/" + staff.membershipId()).content(promoteMyself))
			.andExpect(status().isForbidden());

		// Nobody promoted themself.
		enter(this.a, officer.session()).andExpect(jsonPath("$.roles", contains("IT_OFFICER")));
		enter(this.a, staff.session()).andExpect(jsonPath("$.roles", contains("STAFF")));
	}

	// --- institutions stay apart ------------------------------------------------------------

	@Test
	void anAdministratorCannotSeeOrTouchAnotherInstitutionsMembers() throws Exception {
		JoinedMember memberOfA = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		String promote = "{\"roles\": [\"INSTITUTION_ADMIN\"]}";

		// B's list never includes A's people.
		asAdminOf(this.b, get(members(this.b)))
			.andExpect(jsonPath("$.content[*].email", contains(this.b.administrator().email())));

		// Through their own institution's address: A's member is not in B.
		asAdminOf(this.b, get(members(this.b) + "/" + memberOfA.membershipId())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("membership.not-found"));
		asAdminOf(this.b, put(members(this.b) + "/" + memberOfA.membershipId()).content(promote))
			.andExpect(status().isNotFound());
		asAdminOf(this.b, post(members(this.b) + "/" + memberOfA.membershipId() + "/remove"))
			.andExpect(status().isNotFound());

		// Through A's address: they are not a member of A, so A does not exist for them.
		asAdminOf(this.b, get(members(this.a))).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		asAdminOf(this.b, put(members(this.a) + "/" + memberOfA.membershipId()).content(promote))
			.andExpect(status().isNotFound());
		asAdminOf(this.b,
				post(members(this.a) + "/invitations").content(
						"{\"email\": \"%s\", \"displayName\": \"Planted\", \"roles\": [\"INSTITUTION_ADMIN\"]}"
							.formatted(this.b.administrator().email())))
			.andExpect(status().isNotFound());

		// A's member is untouched, and B's administrator did not get into A.
		enter(this.a, memberOfA.session()).andExpect(jsonPath("$.roles", contains("STAFF")));
		enter(this.a, this.b.administrator().session()).andExpect(status().isNotFound());
	}

}
