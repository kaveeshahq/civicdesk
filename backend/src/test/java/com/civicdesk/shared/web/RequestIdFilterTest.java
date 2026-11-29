package com.civicdesk.shared.web;

import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class RequestIdFilterTest {

	private final RequestIdFilter filter = new RequestIdFilter();

	@Test
	void generatesAnIdWhenTheCallerSendsNone() throws Exception {
		MockHttpServletResponse response = new MockHttpServletResponse();
		AtomicReference<String> seenInsideRequest = new AtomicReference<>();

		this.filter.doFilter(new MockHttpServletRequest(), response, capture(seenInsideRequest));

		String header = response.getHeader(RequestIdFilter.HEADER);
		assertThat(header).isNotBlank();
		assertThat(seenInsideRequest.get()).isEqualTo(header);
	}

	@Test
	void keepsASafeIdSuppliedByTheCaller() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader(RequestIdFilter.HEADER, "client-trace_01.A");
		MockHttpServletResponse response = new MockHttpServletResponse();

		this.filter.doFilter(request, response, capture(new AtomicReference<>()));

		assertThat(response.getHeader(RequestIdFilter.HEADER)).isEqualTo("client-trace_01.A");
	}

	@ParameterizedTest
	@ValueSource(strings = { "abc\nFAKE LOG LINE", "has spaces", "<script>", "",
			"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" })
	void replacesAnIdThatCouldCorruptTheLogs(String unsafe) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader(RequestIdFilter.HEADER, unsafe);
		MockHttpServletResponse response = new MockHttpServletResponse();

		this.filter.doFilter(request, response, capture(new AtomicReference<>()));

		assertThat(response.getHeader(RequestIdFilter.HEADER)).isNotEqualTo(unsafe).matches("[0-9a-f-]{36}");
	}

	@Test
	void clearsTheIdOnceTheRequestIsDone() throws Exception {
		this.filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(),
				capture(new AtomicReference<>()));

		assertThat(RequestIdFilter.currentRequestId()).isNull();
	}

	private static FilterChain capture(AtomicReference<String> target) {
		return (request, response) -> target.set(RequestIdFilter.currentRequestId());
	}

}
