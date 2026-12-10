package com.civicdesk.identity;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestData;
import com.civicdesk.TestSessions;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static com.civicdesk.TestCsrf.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Signing in and out, end to end, against the real database. */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class AuthApiIT {

	private static final String LOGIN = "/api/v1/auth/login";

	private static final String LOGOUT = "/api/v1/auth/logout";

	private static final String ME = "/api/v1/auth/me";

	private static final String CSRF = "/api/v1/auth/csrf";

	private static final String ADMIN = PostgresTestDatabase.ADMIN_EMAIL;

	private static final String ADMIN_PASSWORD = PostgresTestDatabase.ADMIN_PASSWORD;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	private ResultActions login(String email, String password) throws Exception {
		return this.mockMvc.perform(post(LOGIN).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(TestSessions.credentials(email, password)));
	}

	private String newAccount() {
		return TestData.insertAccount(this.jdbcTemplate, this.passwordEncoder, true);
	}

	// --- signing in -------------------------------------------------------------------------

	@Test
	void signingInReturnsTheUserAndStartsASession() throws Exception {
		MvcResult result = login(ADMIN, ADMIN_PASSWORD).andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(TestData.adminId(this.jdbcTemplate).toString()))
			.andExpect(jsonPath("$.email").value(ADMIN))
			.andExpect(jsonPath("$.displayName").value("Platform Administrator"))
			.andExpect(jsonPath("$.platformAdministrator").value(true))
			.andExpect(jsonPath("$.password").doesNotExist())
			.andExpect(jsonPath("$.passwordHash").doesNotExist())
			.andReturn();
		MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);

		assertThat(session).isNotNull();
		this.mockMvc.perform(get(ME).session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value(ADMIN))
			.andExpect(jsonPath("$.platformAdministrator").value(true));
	}

	@Test
	void anOrdinaryAccountCanSignInButIsNotAnAdministrator() throws Exception {
		login(newAccount(), TestData.USER_PASSWORD).andExpect(status().isOk())
			.andExpect(jsonPath("$.platformAdministrator").value(false));
	}

	@Test
	void theEmailIsNotCaseSensitiveAndSurroundingSpacesAreIgnored() throws Exception {
		login("  " + ADMIN.toUpperCase() + " ", ADMIN_PASSWORD).andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value(ADMIN));
	}

	/**
	 * A wrong password, an unknown email and a disabled account must be indistinguishable,
	 * otherwise the sign-in form tells an attacker which emails have accounts.
	 */
	@Test
	void everyKindOfFailedSignInGetsTheSameAnswer() throws Exception {
		String disabled = TestData.insertAccount(this.jdbcTemplate, this.passwordEncoder, false);
		String wrongPassword = failedSignInBody(newAccount(), "not-the-password");
		String unknownEmail = failedSignInBody("nobody-" + System.nanoTime() + "@civicdesk.test", "whatever-pw");
		String disabledAccount = failedSignInBody(disabled, TestData.USER_PASSWORD);

		assertThat(JsonPath.<String>read(wrongPassword, "$.code")).isEqualTo("auth.invalid-credentials");
		assertThat(withoutRequestId(unknownEmail)).isEqualTo(withoutRequestId(wrongPassword));
		assertThat(withoutRequestId(disabledAccount)).isEqualTo(withoutRequestId(wrongPassword));
	}

	@Test
	void aFailedSignInStartsNoSession() throws Exception {
		MvcResult result = login(ADMIN, "not-the-password").andExpect(status().isUnauthorized()).andReturn();

		assertThat(result.getRequest().getSession(false)).isNull();
	}

	@Test
	void emailAndPasswordAreRequired() throws Exception {
		this.mockMvc.perform(post(LOGIN).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
	}

	// --- session safety ---------------------------------------------------------------------

	/**
	 * Session fixation: an attacker gets the victim's browser to use a session id the attacker
	 * knows, then waits for the victim to sign in. Signing in must discard that session.
	 */
	@Test
	void signingInDiscardsAnySessionTheBrowserAlreadyHad() throws Exception {
		MockHttpSession planted = new MockHttpSession();
		String plantedId = planted.getId();

		MvcResult result = this.mockMvc
			.perform(post(LOGIN).session(planted)
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(TestSessions.credentials(ADMIN, ADMIN_PASSWORD)))
			.andExpect(status().isOk())
			.andReturn();

		HttpSession issued = result.getRequest().getSession(false);
		assertThat(planted.isInvalid()).isTrue();
		assertThat(issued).isNotNull();
		assertThat(issued.getId()).isNotEqualTo(plantedId);
	}

	@Test
	void whoAmIRequiresASession() throws Exception {
		this.mockMvc.perform(get(ME))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("auth.unauthenticated"));
	}

	// --- CSRF -------------------------------------------------------------------------------

	/** The flow a real browser client follows, with no test shortcuts. */
	@Test
	void aClientCanFetchACsrfTokenAndUseItToSignIn() throws Exception {
		MvcResult tokenResult = this.mockMvc.perform(get(CSRF))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN"))
			.andExpect(jsonPath("$.token").isNotEmpty())
			.andExpect(cookie().exists("XSRF-TOKEN"))
			.andReturn();
		Cookie tokenCookie = tokenResult.getResponse().getCookie("XSRF-TOKEN");
		String tokenInBody = JsonPath.read(tokenResult.getResponse().getContentAsString(), "$.token");

		// The value in the response body is the one to send in the header. It must be the
		// plain token, identical to the cookie; a scrambled form would be rejected.
		assertThat(tokenInBody).isEqualTo(tokenCookie.getValue());

		MvcResult signedIn = this.mockMvc
			.perform(post(LOGIN).cookie(tokenCookie)
				.header("X-XSRF-TOKEN", tokenInBody)
				.contentType(MediaType.APPLICATION_JSON)
				.content(TestSessions.credentials(ADMIN, ADMIN_PASSWORD)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value(ADMIN))
			.andReturn();

		// Signing in issues a new token, so one planted before sign-in is useless afterwards.
		Cookie tokenAfterSignIn = signedIn.getResponse().getCookie("XSRF-TOKEN");
		assertThat(tokenAfterSignIn).isNotNull();
		assertThat(tokenAfterSignIn.getValue()).isNotEmpty().isNotEqualTo(tokenCookie.getValue());
	}

	@Test
	void signingInWithoutACsrfTokenIsRefused() throws Exception {
		this.mockMvc
			.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
				.content(TestSessions.credentials(ADMIN, ADMIN_PASSWORD)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.csrf-token-invalid"));
	}

	/** The cookie alone is what a forged cross-site request would carry; it must not be enough. */
	@Test
	void theCsrfCookieAloneIsNotEnough() throws Exception {
		Cookie tokenCookie = this.mockMvc.perform(get(CSRF)).andReturn().getResponse().getCookie("XSRF-TOKEN");

		this.mockMvc
			.perform(post(LOGIN).cookie(tokenCookie)
				.contentType(MediaType.APPLICATION_JSON)
				.content(TestSessions.credentials(ADMIN, ADMIN_PASSWORD)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.csrf-token-invalid"));
	}

	// --- signing out ------------------------------------------------------------------------

	@Test
	void signingOutEndsTheSession() throws Exception {
		MockHttpSession session = TestSessions.signInAsAdmin(this.mockMvc);
		this.mockMvc.perform(get(ME).session(session)).andExpect(status().isOk());

		this.mockMvc.perform(post(LOGOUT).session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isNoContent())
			.andExpect(header().doesNotExist(HttpHeaders.LOCATION));

		assertThat(session.isInvalid()).isTrue();
		this.mockMvc.perform(get(ME).session(session)).andExpect(status().isUnauthorized());
	}

	@Test
	void signingOutNeedsACsrfTokenSoAnotherSiteCannotSignTheUserOut() throws Exception {
		MockHttpSession session = TestSessions.signInAsAdmin(this.mockMvc);

		this.mockMvc.perform(post(LOGOUT).session(session).contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isForbidden());

		this.mockMvc.perform(get(ME).session(session)).andExpect(status().isOk());
	}

	// --- throttling -------------------------------------------------------------------------

	@Test
	void repeatedFailuresLockSignInForThatEmailEvenWithTheRightPassword() throws Exception {
		String email = newAccount();
		for (int attempt = 0; attempt < LoginThrottle.MAX_FAILURES; attempt++) {
			login(email, "wrong-guess-" + attempt).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("auth.invalid-credentials"));
		}

		login(email, TestData.USER_PASSWORD).andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.code").value("auth.too-many-attempts"));

		// Other people are not affected.
		login(newAccount(), TestData.USER_PASSWORD).andExpect(status().isOk());
	}

	@Test
	void aSuccessfulSignInResetsTheFailureCount() throws Exception {
		String email = newAccount();
		for (int round = 0; round < 3; round++) {
			for (int attempt = 0; attempt < LoginThrottle.MAX_FAILURES - 1; attempt++) {
				login(email, "wrong-guess").andExpect(status().isUnauthorized());
			}
			login(email, TestData.USER_PASSWORD).andExpect(status().isOk());
		}
	}

	private String failedSignInBody(String email, String password) throws Exception {
		return login(email, password).andExpect(status().isUnauthorized())
			.andReturn()
			.getResponse()
			.getContentAsString();
	}

	/** Every response carries its own request id; everything else must match. */
	private static String withoutRequestId(String problemJson) {
		return problemJson.replaceAll("\"requestId\":\"[^\"]*\"", "\"requestId\":\"-\"");
	}

}
