package com.civicdesk;

import java.util.UUID;
import java.util.stream.Stream;

import jakarta.servlet.http.Cookie;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Adds a CSRF token to a test request the way a browser does: the same value in the
 * {@code XSRF-TOKEN} cookie and in the {@code X-XSRF-TOKEN} header.
 *
 * <p>Spring Security's own test helper of the same name is deliberately not used. It replaces
 * the application's cookie-based token store with a session-based one for the rest of the
 * test run, which hides how the real application behaves (and makes anonymous requests appear
 * to create sessions).
 */
public final class TestCsrf {

	public static final String COOKIE = "XSRF-TOKEN";

	public static final String HEADER = "X-XSRF-TOKEN";

	private TestCsrf() {
	}

	/** A valid token: cookie and header agree. */
	public static RequestPostProcessor csrf() {
		String token = UUID.randomUUID().toString();
		return (request) -> with(request, token, token);
	}

	/** What a forged request would look like if the attacker guessed: cookie and header differ. */
	public static RequestPostProcessor mismatchedCsrf() {
		return (request) -> with(request, UUID.randomUUID().toString(), UUID.randomUUID().toString());
	}

	private static MockHttpServletRequest with(MockHttpServletRequest request, String cookieValue,
			String headerValue) {
		Cookie[] existing = (request.getCookies() != null) ? request.getCookies() : new Cookie[0];
		request.setCookies(Stream.concat(Stream.of(existing), Stream.of(new Cookie(COOKIE, cookieValue)))
			.toArray(Cookie[]::new));
		request.addHeader(HEADER, headerValue);
		return request;
	}

}
