package com.civicdesk.shared.security;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Requires every request that changes something under {@code /api/} to declare
 * {@code Content-Type: application/json}, even when it has no body.
 *
 * <p>This is a guard against cross-site request forgery. A web page on another site can make
 * a visitor's browser send a form post to this API, but it cannot make the browser send a
 * JSON content type without the browser first asking this server for permission, which is
 * never given. So a request that carries the JSON content type was not forged that way.
 */
class JsonOnlyWriteFilter extends OncePerRequestFilter {

	private static final Set<String> CHANGING_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

	private final HandlerExceptionResolver resolver;

	JsonOnlyWriteFilter(HandlerExceptionResolver resolver) {
		this.resolver = resolver;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !CHANGING_METHODS.contains(request.getMethod()) || !request.getRequestURI().startsWith("/api/");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {
		MediaType contentType = parse(request.getContentType());
		if (contentType != null && MediaType.APPLICATION_JSON.isCompatibleWith(contentType)) {
			filterChain.doFilter(request, response);
			return;
		}
		this.resolver.resolveException(request, response, null,
				new HttpMediaTypeNotSupportedException(contentType, List.of(MediaType.APPLICATION_JSON)));
	}

	private static MediaType parse(String contentType) {
		if (contentType == null || contentType.isBlank()) {
			return null;
		}
		try {
			return MediaType.parseMediaType(contentType);
		}
		catch (InvalidMediaTypeException ex) {
			return null;
		}
	}

}
