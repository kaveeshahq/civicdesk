package com.civicdesk.shared.security;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.servlet.HandlerExceptionResolver;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which requests that change something are let through. The point of the filter is that a
 * web page on another site cannot produce a request that passes it.
 */
class JsonOnlyWriteFilterTest {

	private static final String UPLOADS = "/api/v1/institutions/1/letters/2/files";

	private static final String MULTIPART = "multipart/form-data; boundary=----x";

	private final AtomicReference<Exception> refusedWith = new AtomicReference<>();

	private final HandlerExceptionResolver resolver = (request, response, handler, ex) -> {
		this.refusedWith.set(ex);
		return null;
	};

	private final JsonOnlyWriteFilter filter = new JsonOnlyWriteFilter(this.resolver, "X-XSRF-TOKEN");

	/** @return whether the request got past the filter */
	private boolean passes(MockHttpServletRequest request) throws Exception {
		this.refusedWith.set(null);
		MockFilterChain chain = new MockFilterChain();
		this.filter.doFilter(request, new MockHttpServletResponse(), chain);
		return chain.getRequest() != null;
	}

	private static MockHttpServletRequest request(String method, String uri, String contentType) {
		MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
		request.setContentType(contentType);
		return request;
	}

	private static MockHttpServletRequest upload(String uri) {
		MockHttpServletRequest request = request("POST", uri, MULTIPART);
		request.addHeader("X-XSRF-TOKEN", "a-token");
		return request;
	}

	@Test
	void aChangeSentAsJsonPasses() throws Exception {
		assertThat(passes(request("POST", "/api/v1/things", "application/json"))).isTrue();
		assertThat(passes(request("PUT", "/api/v1/things/1", "application/json;charset=UTF-8"))).isTrue();
		assertThat(passes(request("DELETE", "/api/v1/things/1", "application/json"))).isTrue();
	}

	@Test
	void aChangeSentAsAnythingAFormCanSendIsRefused() throws Exception {
		for (String contentType : new String[] { null, "", "text/plain", "application/x-www-form-urlencoded",
				MULTIPART, "not a content type" }) {
			assertThat(passes(request("POST", "/api/v1/things", contentType))).as(String.valueOf(contentType)).isFalse();
			assertThat(this.refusedWith.get()).isInstanceOf(HttpMediaTypeNotSupportedException.class);
		}
	}

	@Test
	void readingAndRequestsOutsideTheApiAreNotLookedAt() throws Exception {
		assertThat(passes(request("GET", "/api/v1/things", null))).isTrue();
		assertThat(passes(request("POST", "/actuator/health", "text/plain"))).isTrue();
	}

	@Test
	void anUploadMayBeAFormWhenItCarriesTheCsrfHeader() throws Exception {
		assertThat(passes(upload(UPLOADS))).isTrue();
	}

	/** Without the header an upload is exactly what another site could make a browser send. */
	@Test
	void anUploadWithoutTheCsrfHeaderIsRefusedBeforeItIsRead() throws Exception {
		MockHttpServletRequest blankHeader = request("POST", UPLOADS, MULTIPART);
		blankHeader.addHeader("X-XSRF-TOKEN", "  ");

		assertThat(passes(request("POST", UPLOADS, MULTIPART))).isFalse();
		assertThat(this.refusedWith.get()).isInstanceOf(CsrfException.class);
		assertThat(passes(blankHeader)).isFalse();
		assertThat(this.refusedWith.get()).isInstanceOf(CsrfException.class);
	}

	@Test
	void onlyAPostToAFilesPathCountsAsAnUpload() throws Exception {
		MockHttpServletRequest put = upload(UPLOADS);
		put.setMethod("PUT");

		assertThat(passes(upload("/api/v1/institutions/1/letters"))).isFalse();
		assertThat(passes(upload(UPLOADS + "/3/withdraw"))).isFalse();
		assertThat(passes(put)).isFalse();
		assertThat(this.refusedWith.get()).isInstanceOf(HttpMediaTypeNotSupportedException.class);
	}

	/** The header alone opens nothing: other kinds of form are still refused on an upload path. */
	@Test
	void anUploadPathStillRefusesOtherKindsOfForm() throws Exception {
		MockHttpServletRequest urlEncoded = upload(UPLOADS);
		urlEncoded.setContentType("application/x-www-form-urlencoded");
		MockHttpServletRequest text = upload(UPLOADS);
		text.setContentType("text/plain");

		assertThat(passes(urlEncoded)).isFalse();
		assertThat(passes(text)).isFalse();
	}

}
