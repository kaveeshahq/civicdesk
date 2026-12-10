package com.civicdesk.accesscontrol;

import java.util.Map;
import java.util.UUID;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Inviting the first Institution Administrator and accepting the invitation, end to end.
 * This is also where the rule "no institution goes live without someone in charge" is
 * checked.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class InvitationIT {

	private static final String PLATFORM = "/api/v1/platform/institutions";

	private static final String PASSWORD = TestInstitutions.MEMBER_PASSWORD;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	private MockHttpSession platformAdmin;

	private UUID institution;

	@BeforeEach
	void aPendingInstitution() throws Exception {
		this.platformAdmin = TestSessions.signInAsAdmin(this.mockMvc);
		String code = TestData.uniqueInstitutionCode();
		this.institution = TestInstitutions.create(this.mockMvc, this.platformAdmin, code, "Institution " + code);
	}

	private ResultActions asPlatformAdmin(String path, String body) throws Exception {
		return this.mockMvc.perform(post(path).session(this.platformAdmin)
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	private ResultActions activate() throws Exception {
		return asPlatformAdmin(PLATFORM + "/" + this.institution + "/activate", "");
	}

	private String invite(String email) throws Exception {
		return TestInstitutions.inviteAdministrator(this.mockMvc, this.platformAdmin, this.institution, email);
	}

	private ResultActions lookup(String token) throws Exception {
		return this.mockMvc.perform(post("/api/v1/invitations/lookup").with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"token\": \"" + token + "\"}"));
	}

	private Map<String, Object> membershipRow(String email) {
		return TestData.inInstitution(this.transactionTemplate, this.institution,
				() -> this.jdbcTemplate.queryForMap("""
						SELECT m.status, m.invitation_token_hash, m.invitation_expires_at, m.accepted_at
						  FROM institution_membership m
						 WHERE m.user_id = (SELECT id FROM user_account WHERE email = ?)
						""", email));
	}

	// --- the activation rule ----------------------------------------------------------------

	@Test
	void anInstitutionCannotBeActivatedUntilAnAdministratorIsAssigned() throws Exception {
		activate().andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("institution.activation-blocked"))
			.andExpect(jsonPath("$.detail")
				.value("Assign at least one Institution Administrator before activating the institution."));

		// Inviting is enough; the platform does not have to wait for the person to accept.
		invite(TestInstitutions.uniqueEmail());

		activate().andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
	}

	// --- inviting ---------------------------------------------------------------------------

	@Test
	void invitingCreatesAnAccountWithoutAPasswordAndReturnsTheTokenOnce() throws Exception {
		String email = TestInstitutions.uniqueEmail();

		String response = TestInstitutions
			.inviteAdministratorRequest(this.mockMvc, this.platformAdmin, this.institution, email)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.email").value(email))
			.andExpect(jsonPath("$.roles[0]").value("INSTITUTION_ADMIN"))
			.andExpect(jsonPath("$.token").isNotEmpty())
			.andExpect(jsonPath("$.expiresAt").isNotEmpty())
			.andReturn()
			.getResponse()
			.getContentAsString();
		String token = com.jayway.jsonpath.JsonPath.read(response, "$.token");
		String secret = token.substring(token.indexOf('.') + 1);

		assertThat(token).startsWith(this.institution + ".");
		assertThat(this.jdbcTemplate.queryForObject("SELECT password_hash FROM user_account WHERE email = ?",
				String.class, email))
			.isNull();
		// Only a hash of the secret is stored: the database alone cannot be used to accept.
		Map<String, Object> row = membershipRow(email);
		assertThat(row.get("status")).isEqualTo("INVITED");
		assertThat((String) row.get("invitation_token_hash")).hasSize(64).doesNotContain(secret);
	}

	@Test
	void theInvitedPersonCannotSignInBeforeAccepting() throws Exception {
		String email = TestInstitutions.uniqueEmail();
		invite(email);

		this.mockMvc
			.perform(post("/api/v1/auth/login").with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(TestSessions.credentials(email, PASSWORD)))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void invitingAgainBeforeAcceptanceIssuesANewLinkAndCancelsTheOldOne() throws Exception {
		String email = TestInstitutions.uniqueEmail();
		String first = invite(email);
		String second = invite(email);

		assertThat(second).isNotEqualTo(first);
		TestInstitutions.accept(this.mockMvc, first, PASSWORD)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("invitation.invalid"));
		TestInstitutions.accept(this.mockMvc, second, PASSWORD).andExpect(status().isOk());
	}

	@Test
	void someoneWhoIsAlreadyAMemberCannotBeInvitedAgain() throws Exception {
		String email = TestInstitutions.uniqueEmail();
		TestInstitutions.accept(this.mockMvc, invite(email), PASSWORD).andExpect(status().isOk());

		TestInstitutions.inviteAdministratorRequest(this.mockMvc, this.platformAdmin, this.institution, email)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("membership.already-exists"));
	}

	/** Platform administration and institution data stay apart. */
	@Test
	void aPlatformAdministratorCannotBeMadeAMemberOfAnInstitution() throws Exception {
		TestInstitutions
			.inviteAdministratorRequest(this.mockMvc, this.platformAdmin, this.institution,
					PostgresTestDatabase.ADMIN_EMAIL)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("membership.platform-administrator-not-allowed"));

		// Not even by using a different letter case for their email.
		TestInstitutions
			.inviteAdministratorRequest(this.mockMvc, this.platformAdmin, this.institution,
					PostgresTestDatabase.ADMIN_EMAIL.toUpperCase())
			.andExpect(status().isConflict());
	}

	@Test
	void onlyAPlatformAdministratorCanAssignAnInstitutionAdministrator() throws Exception {
		String path = PLATFORM + "/" + this.institution + "/administrators";
		String body = "{\"email\": \"" + TestInstitutions.uniqueEmail() + "\", \"displayName\": \"Someone\"}";
		String ordinary = TestData.insertAccount(this.jdbcTemplate, this.passwordEncoder, true);
		MockHttpSession ordinarySession = TestSessions.signIn(this.mockMvc, ordinary, TestData.USER_PASSWORD);

		this.mockMvc.perform(post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isUnauthorized());
		this.mockMvc
			.perform(post(path).session(ordinarySession)
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
			.andExpect(status().isForbidden());
	}

	@Test
	void peopleCannotBeInvitedToAnInstitutionThatIsClosedOrDoesNotExist() throws Exception {
		asPlatformAdmin(PLATFORM + "/" + this.institution + "/deactivate", "{\"reason\": \"Created by mistake\"}")
			.andExpect(status().isOk());

		TestInstitutions
			.inviteAdministratorRequest(this.mockMvc, this.platformAdmin, this.institution,
					TestInstitutions.uniqueEmail())
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("institution.not-open-for-invitations"));
		TestInstitutions
			.inviteAdministratorRequest(this.mockMvc, this.platformAdmin, UUID.randomUUID(),
					TestInstitutions.uniqueEmail())
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
	}

	@Test
	void anInvitationNeedsAValidEmailAndAName() throws Exception {
		String path = PLATFORM + "/" + this.institution + "/administrators";

		asPlatformAdmin(path, "{\"email\": \"not-an-email\", \"displayName\": \"Someone\"}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("email"));
		asPlatformAdmin(path, "{\"email\": \"" + TestInstitutions.uniqueEmail() + "\", \"displayName\": \" \"}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("displayName"));
	}

	// --- looking at an invitation -----------------------------------------------------------

	@Test
	void theLinkShowsWhatTheInvitationIsFor() throws Exception {
		String email = TestInstitutions.uniqueEmail();

		lookup(invite(email)).andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value(email))
			.andExpect(jsonPath("$.displayName").value("Invited Person"))
			.andExpect(jsonPath("$.institutionName").isNotEmpty())
			.andExpect(jsonPath("$.passwordRequired").value(true))
			.andExpect(jsonPath("$.expiresAt").isNotEmpty());
	}

	// --- accepting --------------------------------------------------------------------------

	@Test
	void acceptingSetsThePasswordAndMakesThePersonAMember() throws Exception {
		String email = TestInstitutions.uniqueEmail();

		TestInstitutions.accept(this.mockMvc, invite(email), PASSWORD)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.institutionId").value(this.institution.toString()))
			.andExpect(jsonPath("$.email").value(email));

		Map<String, Object> row = membershipRow(email);
		assertThat(row.get("status")).isEqualTo("ACTIVE");
		assertThat(row.get("invitation_token_hash")).isNull();
		assertThat(row.get("accepted_at")).isNotNull();
		// The chosen password works, and is stored hashed.
		TestSessions.signIn(this.mockMvc, email, PASSWORD);
		assertThat(this.jdbcTemplate.queryForObject("SELECT password_hash FROM user_account WHERE email = ?",
				String.class, email))
			.startsWith("{bcrypt}");
	}

	@Test
	void anInvitationCanBeAcceptedOnlyOnce() throws Exception {
		String token = invite(TestInstitutions.uniqueEmail());
		TestInstitutions.accept(this.mockMvc, token, PASSWORD).andExpect(status().isOk());

		TestInstitutions.accept(this.mockMvc, token, "another-password-456")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("invitation.invalid"));
		lookup(token).andExpect(status().isBadRequest());
	}

	@Test
	void aNewPersonMustChooseAPasswordOfReasonableLength() throws Exception {
		String token = invite(TestInstitutions.uniqueEmail());

		TestInstitutions.accept(this.mockMvc, token, null)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("invitation.password-required"));
		TestInstitutions.accept(this.mockMvc, token, "too-short")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"))
			.andExpect(jsonPath("$.errors[0].field").value("password"));

		// Neither failed attempt used up the invitation.
		TestInstitutions.accept(this.mockMvc, token, PASSWORD).andExpect(status().isOk());
	}

	/** Wrong, altered, expired and made-up links all get the same answer. */
	@Test
	void anythingThatIsNotAValidUnexpiredLinkIsRefusedTheSameWay() throws Exception {
		String email = TestInstitutions.uniqueEmail();
		String token = invite(email);
		String secret = token.substring(token.indexOf('.') + 1);
		String altered = token.substring(0, token.length() - 1) + (token.endsWith("A") ? "B" : "A");
		String wrongInstitution = UUID.randomUUID() + "." + secret;

		for (String bad : new String[] { altered, wrongInstitution, "nonsense", secret, this.institution + "." }) {
			TestInstitutions.accept(this.mockMvc, bad, PASSWORD)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("invitation.invalid"));
		}

		TestData.inInstitution(this.transactionTemplate, this.institution, () -> this.jdbcTemplate.update("""
				UPDATE institution_membership SET invitation_expires_at = now() - interval '1 minute'
				 WHERE user_id = (SELECT id FROM user_account WHERE email = ?)
				""", email));
		TestInstitutions.accept(this.mockMvc, token, PASSWORD)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("invitation.invalid"));
	}

	// --- someone who already has an account ---------------------------------------------------

	/**
	 * For a person who already has an account, holding the link is not enough: joining an
	 * institution in their name requires being signed in as them. Their password is not
	 * touched.
	 */
	@Test
	void anExistingAccountMustBeSignedInToAcceptAndKeepsItsPassword() throws Exception {
		String existing = TestData.insertAccount(this.jdbcTemplate, this.passwordEncoder, true);
		String someoneElse = TestData.insertAccount(this.jdbcTemplate, this.passwordEncoder, true);
		String token = invite(existing);
		String accept = "{\"token\": \"" + token + "\", \"password\": \"a-password-to-take-over-with\"}";

		lookup(token).andExpect(jsonPath("$.passwordRequired").value(false));

		this.mockMvc
			.perform(post("/api/v1/invitations/accept").with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(accept))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("invitation.sign-in-required"));
		this.mockMvc
			.perform(post("/api/v1/invitations/accept")
				.session(TestSessions.signIn(this.mockMvc, someoneElse, TestData.USER_PASSWORD))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(accept))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("invitation.sign-in-required"));

		this.mockMvc
			.perform(post("/api/v1/invitations/accept")
				.session(TestSessions.signIn(this.mockMvc, existing, TestData.USER_PASSWORD))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(accept))
			.andExpect(status().isOk());

		// The password sent with the request was ignored: the original one still works.
		TestSessions.signIn(this.mockMvc, existing, TestData.USER_PASSWORD);
		assertThat(membershipRow(existing).get("status")).isEqualTo("ACTIVE");
	}

}
