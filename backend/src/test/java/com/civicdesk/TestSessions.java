package com.civicdesk;

import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static com.civicdesk.TestCsrf.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Signs test users in through the real sign-in endpoint and hands back their session. */
public final class TestSessions {

	private TestSessions() {
	}

	/** Signs in and returns the session to attach to later requests with {@code .session(...)}. */
	public static MockHttpSession signIn(MockMvc mockMvc, String email, String password) throws Exception {
		MvcResult result = mockMvc
			.perform(post("/api/v1/auth/login").with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(credentials(email, password)))
			.andExpect(status().isOk())
			.andReturn();
		return (MockHttpSession) result.getRequest().getSession(false);
	}

	public static MockHttpSession signInAsAdmin(MockMvc mockMvc) throws Exception {
		return signIn(mockMvc, PostgresTestDatabase.ADMIN_EMAIL, PostgresTestDatabase.ADMIN_PASSWORD);
	}

	public static String credentials(String email, String password) {
		return "{\"email\": \"" + email + "\", \"password\": \"" + password + "\"}";
	}

}
