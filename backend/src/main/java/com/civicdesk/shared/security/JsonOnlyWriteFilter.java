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
import org.springframework.security.web.csrf.MissingCsrfTokenException;
import org.springframework.util.StringUtils;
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
 *
 * <p>The one exception is a file upload: a {@code POST} to a path ending in {@code /files}
 * may be {@code multipart/form-data}, because a file cannot travel as JSON. A form post is
 * exactly what another site can forge, so an upload must instead carry the CSRF token header
 * before it gets any further. A browser will not add a header of that kind for another site
 * without asking first either, so the guarantee is the same. Checking for the header here
 * also means the server never starts reading an upload in search of a token.
 */
class JsonOnlyWriteFilter extends OncePerRequestFilter {

	/** Where an upload goes: {@code POST .../files}. */
	static final String UPLOAD_PATH_SUFFIX = "/files";

	private static final Set<String> CHANGING_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

	private final HandlerExceptionResolver resolver;

	private final String csrfHeaderName;

	/** @param csrfHeaderName the header that carries the CSRF token */
	JsonOnlyWriteFilter(HandlerExceptionResolver resolver, String csrfHeaderName) {
		this.resolver = resolver;
		this.csrfHeaderName = csrfHeaderName;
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
		if (isUpload(request, contentType)) {
			if (StringUtils.hasText(request.getHeader(this.csrfHeaderName))) {
				filterChain.doFilter(request, response);
				return;
			}
			this.resolver.resolveException(request, response, null, new MissingCsrfTokenException(null));
			return;
		}
		this.resolver.resolveException(request, response, null,
				new HttpMediaTypeNotSupportedException(contentType, List.of(MediaType.APPLICATION_JSON)));
	}

	private static boolean isUpload(HttpServletRequest request, MediaType contentType) {
		return contentType != null && MediaType.MULTIPART_FORM_DATA.isCompatibleWith(contentType)
				&& "POST".equals(request.getMethod()) && request.getRequestURI().endsWith(UPLOAD_PATH_SUFFIX);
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
