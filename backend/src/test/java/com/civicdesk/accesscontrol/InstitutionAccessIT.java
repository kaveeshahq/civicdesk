package com.civicdesk.accesscontrol;

import java.util.UUID;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.Institution;
import com.civicdesk.TestSessions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import static com.civicdesk.TestCsrf.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Who may enter an institution, and as what. Every test here goes through the real sign-in
 * and the real database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class InstitutionAccessIT {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	private Institution a;

	private Institution b;

	@BeforeEach
	void twoActiveInstitutions() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
	}

	private static String membership(UUID institutionId) {
		return "/api/v1/institutions/" + institutionId + "/membership";
	}

	private ResultActions enter(UUID institutionId, MockHttpSession session) throws Exception {
		return this.mockMvc.perform(get(membership(institutionId)).session(session));
	}

	private MockHttpSession newOrdinaryUser() throws Exception {
		String email = TestData.insertAccount(this.jdbcTemplate, this.passwordEncoder, true);
		return TestSessions.signIn(this.mockMvc, email, TestData.USER_PASSWORD);
	}

	private ResultActions asPlatformAdmin(String path, String body) throws Exception {
		return this.mockMvc.perform(post(path).session(TestSessions.signInAsAdmin(this.mockMvc))
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	// --- members ----------------------------------------------------------------------------

	@Test
	void aMemberEntersTheirInstitutionWithTheirRolesAndPermissions() throws Exception {
		enter(this.a.id(), this.a.administrator().session()).andExpect(status().isOk())
			.andExpect(jsonPath("$.institutionId").value(this.a.id().toString()))
			.andExpect(jsonPath("$.membershipId").isNotEmpty())
			.andExpect(jsonPath("$.roles", containsInAnyOrder("INSTITUTION_ADMIN")))
			.andExpect(jsonPath("$.permissions", hasItems("institution.member.view",
					"institution.member.manage", "institution.structure.view", "institution.structure.manage")));
	}

	@Test
	void aPersonCanBelongToTwoInstitutionsWithDifferentRolesInEach() throws Exception {
		TestData.insertActiveMember(this.jdbcTemplate, this.transactionTemplate, this.b.id(),
				this.a.administrator().email(), "STAFF");
		MockHttpSession session = this.a.administrator().session();

		enter(this.a.id(), session).andExpect(jsonPath("$.roles", containsInAnyOrder("INSTITUTION_ADMIN")))
			.andExpect(jsonPath("$.permissions", hasItem("institution.member.manage")));
		enter(this.b.id(), session).andExpect(status().isOk())
			.andExpect(jsonPath("$.roles", containsInAnyOrder("STAFF")))
			.andExpect(jsonPath("$.permissions", hasItem("institution.structure.view")))
			.andExpect(jsonPath("$.permissions", not(hasItem("institution.member.manage"))));
	}

	@Test
	void permissionsOfSeveralRolesAreAddedTogether() throws Exception {
		String email = TestData.insertAccount(this.jdbcTemplate, this.passwordEncoder, true);
		UUID membership = TestData.insertActiveMember(this.jdbcTemplate, this.transactionTemplate, this.a.id(), email,
				"STAFF");
		addRole(this.a.id(), membership, "IT_OFFICER");

		enter(this.a.id(), TestSessions.signIn(this.mockMvc, email, TestData.USER_PASSWORD))
			.andExpect(jsonPath("$.roles", containsInAnyOrder("STAFF", "IT_OFFICER")))
			.andExpect(jsonPath("$.permissions",
					hasItems("institution.member.view", "institution.structure.view")))
			.andExpect(jsonPath("$.permissions", not(hasItem("institution.member.manage"))));
	}

	// --- people who do not belong -----------------------------------------------------------

	/**
	 * Someone else's institution, an institution that does not exist, and an address that is
	 * not an id at all must be indistinguishable, so that nobody can find out which
	 * institutions exist by trying addresses.
	 */
	@Test
	void anotherInstitutionLooksExactlyLikeOneThatDoesNotExist() throws Exception {
		MockHttpSession memberOfA = this.a.administrator().session();
		String someoneElses = notFoundBody(enter(this.b.id(), memberOfA));
		String nonexistent = notFoundBody(enter(UUID.randomUUID(), memberOfA));
		String notAnId = notFoundBody(
				this.mockMvc.perform(get("/api/v1/institutions/not-an-id/membership").session(memberOfA)));
		String noInstitutionId = notFoundBody(this.mockMvc
			.perform(get("/api/v1/institutions/00000000-0000-0000-0000-000000000000/membership").session(memberOfA)));

		assertThat(someoneElses).contains("institution.not-found");
		assertThat(nonexistent).isEqualTo(someoneElses);
		assertThat(notAnId).isEqualTo(someoneElses);
		assertThat(noInstitutionId).isEqualTo(someoneElses);
	}

	@Test
	void aSignedInPersonWithNoMembershipCannotEnter() throws Exception {
		enter(this.a.id(), newOrdinaryUser()).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
	}

	@Test
	void nobodyEntersWithoutSigningIn() throws Exception {
		this.mockMvc.perform(get(membership(this.a.id())))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("auth.unauthenticated"));
	}

	/** Managing the platform gives no way into any institution's workspace. */
	@Test
	void aPlatformAdministratorCannotEnterAnyInstitution() throws Exception {
		enter(this.a.id(), TestSessions.signInAsAdmin(this.mockMvc)).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("institution.platform-administrator-not-allowed"));
	}

	// --- changes take effect on the very next request -----------------------------------------

	@Test
	void suspendingAnInstitutionLocksItsMembersOutUntilItIsReinstated() throws Exception {
		MockHttpSession member = this.a.administrator().session();
		String institution = "/api/v1/platform/institutions/" + this.a.id();
		enter(this.a.id(), member).andExpect(status().isOk());

		asPlatformAdmin(institution + "/suspend", "{\"reason\": \"Annual audit\"}").andExpect(status().isOk());

		enter(this.a.id(), member).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("institution.not-active"));
		// Other institutions carry on.
		enter(this.b.id(), this.b.administrator().session()).andExpect(status().isOk());

		asPlatformAdmin(institution + "/reinstate", "").andExpect(status().isOk());

		enter(this.a.id(), member).andExpect(status().isOk());
	}

	@Test
	void anInstitutionThatIsNotYetActiveCannotBeEntered() throws Exception {
		MockHttpSession platformAdmin = TestSessions.signInAsAdmin(this.mockMvc);
		Institution pending = TestInstitutions.createPendingWithAdministrator(this.mockMvc, platformAdmin);

		enter(pending.id(), pending.administrator().session()).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("institution.not-active"));
	}

	@Test
	void aSuspendedOrRemovedMemberIsLockedOutImmediately() throws Exception {
		MockHttpSession member = this.a.administrator().session();
		enter(this.a.id(), member).andExpect(status().isOk());

		for (String status : new String[] { "SUSPENDED", "REMOVED" }) {
			setMembershipStatus(this.a.id(), this.a.administrator().email(), status);

			enter(this.a.id(), member).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("institution.not-found"));
		}

		setMembershipStatus(this.a.id(), this.a.administrator().email(), "ACTIVE");
		enter(this.a.id(), member).andExpect(status().isOk());
	}

	@Test
	void takingARoleAwayRemovesItsPermissionsImmediately() throws Exception {
		MockHttpSession member = this.a.administrator().session();
		enter(this.a.id(), member).andExpect(jsonPath("$.permissions", hasItem("institution.member.manage")));

		TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> this.jdbcTemplate.update("""
				UPDATE institution_membership_role SET revoked_at = now(), revoked_by = ?
				 WHERE role_code = 'INSTITUTION_ADMIN'
				""", TestData.adminId(this.jdbcTemplate)));

		// Still a member, but with no role there is nothing they may do.
		enter(this.a.id(), member).andExpect(status().isOk())
			.andExpect(jsonPath("$.roles", empty()))
			.andExpect(jsonPath("$.permissions", empty()));
	}

	// --- "which institutions do I belong to?" -------------------------------------------------

	@Test
	void aPersonSeesTheInstitutionsTheyBelongToAndNoOthers() throws Exception {
		MockHttpSession session = this.a.administrator().session();

		this.mockMvc.perform(get("/api/v1/me/institutions").session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].id").value(this.a.id().toString()))
			.andExpect(jsonPath("$[0].code").value(this.a.code()))
			.andExpect(jsonPath("$[0].name").value(this.a.name()))
			.andExpect(jsonPath("$[0].status").value("ACTIVE"));

		TestData.insertActiveMember(this.jdbcTemplate, this.transactionTemplate, this.b.id(),
				this.a.administrator().email(), "STAFF");

		this.mockMvc.perform(get("/api/v1/me/institutions").session(session))
			.andExpect(jsonPath("$[*].id", containsInAnyOrder(this.a.id().toString(), this.b.id().toString())));
	}

	@Test
	void anInvitationThatHasNotBeenAcceptedIsNotAMembershipYet() throws Exception {
		String email = TestData.insertAccount(this.jdbcTemplate, this.passwordEncoder, true);
		TestInstitutions.inviteAdministrator(this.mockMvc, TestSessions.signInAsAdmin(this.mockMvc), this.a.id(),
				email);
		MockHttpSession session = TestSessions.signIn(this.mockMvc, email, TestData.USER_PASSWORD);

		this.mockMvc.perform(get("/api/v1/me/institutions").session(session)).andExpect(jsonPath("$", empty()));
		enter(this.a.id(), session).andExpect(status().isNotFound());
	}

	@Test
	void peopleWithNoMembershipsBelongNowhere() throws Exception {
		this.mockMvc.perform(get("/api/v1/me/institutions").session(newOrdinaryUser()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", empty()));
		this.mockMvc.perform(get("/api/v1/me/institutions").session(TestSessions.signInAsAdmin(this.mockMvc)))
			.andExpect(jsonPath("$", empty()));
		this.mockMvc.perform(get("/api/v1/me/institutions")).andExpect(status().isUnauthorized());
	}

	private String notFoundBody(ResultActions result) throws Exception {
		return result.andExpect(status().isNotFound())
			.andReturn()
			.getResponse()
			.getContentAsString()
			.replaceAll("\"requestId\":\"[^\"]*\"", "\"requestId\":\"-\"");
	}

	private void setMembershipStatus(UUID institutionId, String email, String status) {
		TestData.inInstitution(this.transactionTemplate, institutionId, () -> this.jdbcTemplate.update("""
				UPDATE institution_membership SET status = ?
				 WHERE user_id = (SELECT id FROM user_account WHERE email = ?)
				""", status, email));
	}

	private void addRole(UUID institutionId, UUID membershipId, String roleCode) {
		UUID admin = TestData.adminId(this.jdbcTemplate);
		TestData.inInstitution(this.transactionTemplate, institutionId, () -> this.jdbcTemplate.update("""
				INSERT INTO institution_membership_role (institution_id, membership_id, role_code, created_by, updated_by)
				VALUES (?, ?, ?, ?, ?)
				""", institutionId, membershipId, roleCode, admin, admin));
	}

}
