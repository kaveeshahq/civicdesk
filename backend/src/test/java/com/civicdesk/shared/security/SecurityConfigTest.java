package com.civicdesk.shared.security;

import com.civicdesk.shared.web.RequestIdFilter;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static com.civicdesk.TestCsrf.csrf;
import static com.civicdesk.TestCsrf.mismatchedCsrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Proves the security policy is default-deny: a path that nobody has deliberately opened is
 * closed, whether or not the caller is signed in.
 *
 * <p>Naming this class as the only "controller" loads no real controllers at all, which is
 * what a test about unopened paths needs.
 */
@WebMvcTest(controllers = SecurityConfigTest.class)
@Import(SecurityConfig.class)
class SecurityConfigTest {

	@Autowired
	private MockMvc mockMvc;

	@ParameterizedTest
	@ValueSource(strings = { "/", "/api/v1/platform/anything", "/api/v1/anything", "/api/v1/auth/me",
			"/actuator/env", "/error" })
	void anonymousCallerIsRejectedEverywhereThatIsNotExplicitlyOpen(String path) throws Exception {
		this.mockMvc.perform(get(path))
			.andExpect(status().isUnauthorized())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("auth.unauthenticated"))
			.andExpect(jsonPath("$.requestId").isNotEmpty())
			.andExpect(header().exists(RequestIdFilter.HEADER));
	}

	@Test
	void anonymousWriteIsRejected() throws Exception {
		this.mockMvc
			.perform(post("/api/v1/platform/institutions").with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
			.andExpect(status().isUnauthorized());
	}

	/**
	 * Being rejected must not start a session: anonymous visitors cost the server nothing. The
	 * only cookie handed out is the CSRF token, which is held by the browser alone and stored
	 * nowhere on the server.
	 */
	@Test
	void rejectionStartsNoSessionAndDoesNotPromptTheBrowserForCredentials() throws Exception {
		this.mockMvc.perform(get("/api/v1/anything"))
			.andExpect(status().isUnauthorized())
			.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
			.andExpect((result) -> assertThat(result.getRequest().getSession(false)).isNull())
			.andExpect((result) -> assertThat(result.getResponse().getCookies()).extracting(Cookie::getName)
				.containsOnly("XSRF-TOKEN"));
	}

	// --- CSRF -------------------------------------------------------------------------------

	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void aChangeWithoutACsrfTokenIsRefusedEvenForASignedInAdministrator() throws Exception {
		this.mockMvc
			.perform(post("/api/v1/platform/institutions").contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isForbidden())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("auth.csrf-token-invalid"));
	}

	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void aChangeWithAWrongCsrfTokenIsRefused() throws Exception {
		this.mockMvc
			.perform(post("/api/v1/platform/institutions").with(mismatchedCsrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.csrf-token-invalid"));
	}

	@Test
	void signingInAlsoNeedsACsrfToken() throws Exception {
		this.mockMvc
			.perform(post(SecurityConfig.LOGIN_PATH).contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\": \"a@b.test\", \"password\": \"whatever\"}"))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.csrf-token-invalid"));
	}

	@Test
	@WithMockUser
	void readingNeedsNoCsrfToken() throws Exception {
		this.mockMvc.perform(get("/api/v1/platform/anything"))
			.andExpect(jsonPath("$.code").value("auth.forbidden"));
	}

	// --- signed in, but not permitted --------------------------------------------------------

	@Test
	@WithMockUser
	void signedInCallerWithoutThePlatformPermissionIsForbiddenOnPlatformPaths() throws Exception {
		this.mockMvc.perform(get("/api/v1/platform/anything"))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.forbidden"));
	}

	/**
	 * Being a Platform Administrator opens the platform paths only, nothing else. That they
	 * are also kept out of every institution's workspace is proven against the real database
	 * in InstitutionAccessIT.
	 */
	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void platformAdministratorIsStillForbiddenOutsidePlatformPaths() throws Exception {
		this.mockMvc.perform(get("/api/v1/reports/overview"))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.forbidden"));
	}

	@Test
	@WithMockUser
	void signedInCallerIsStillForbiddenOnPathsNobodyOpened() throws Exception {
		this.mockMvc.perform(get("/api/v1/anything"))
			.andExpect(status().isForbidden())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("auth.forbidden"))
			.andExpect(jsonPath("$.requestId").isNotEmpty());
	}

}
