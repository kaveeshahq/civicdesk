package com.civicdesk.shared.security;

import com.civicdesk.shared.web.RequestIdFilter;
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
	@ValueSource(strings = { "/", "/api/v1/platform/anything", "/api/v1/anything", "/actuator/env", "/error" })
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
			.perform(post("/api/v1/platform/institutions").contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void rejectionSetsNoCookieAndDoesNotPromptTheBrowserForCredentials() throws Exception {
		this.mockMvc.perform(get("/api/v1/anything"))
			.andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
			.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
	}

	@Test
	@WithMockUser
	void signedInCallerWithoutThePlatformPermissionIsForbiddenOnPlatformPaths() throws Exception {
		this.mockMvc.perform(get("/api/v1/platform/anything"))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.forbidden"));
	}

	/** Being a Platform Administrator opens the platform paths only, nothing else. */
	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void platformAdministratorIsStillForbiddenOutsidePlatformPaths() throws Exception {
		this.mockMvc.perform(get("/api/v1/institutions/0193a5c2-7d1e-7c3a-9f4b-2a6d8e1f0b3c/cases"))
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
