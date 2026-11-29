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
 */
@WebMvcTest
@Import(SecurityConfig.class)
class SecurityConfigTest {

	@Autowired
	private MockMvc mockMvc;

	@ParameterizedTest
	@ValueSource(strings = { "/", "/api/v1/platform/institutions", "/api/v1/anything", "/actuator/env", "/error" })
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
	void signedInCallerIsStillForbiddenOnPathsNobodyOpened() throws Exception {
		this.mockMvc.perform(get("/api/v1/anything"))
			.andExpect(status().isForbidden())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("auth.forbidden"))
			.andExpect(jsonPath("$.requestId").isNotEmpty());
	}

}
