package com.civicdesk.shared.security;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.civicdesk.shared.tenancy.InstitutionContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Handles every request under {@code /api/v1/institutions/{institutionId}/}.
 *
 * <p>The institution in the URL is only a claim by the caller. Before anything else runs,
 * this filter checks on the server that the signed-in user is an active member of that
 * institution and that the institution is in use. Only then is the rest of the request run
 * with that institution as the current one, which is what scopes every database query, and
 * with the permissions the user's roles give them there.
 *
 * <p>The check is repeated on every request, so removing a member, changing their roles or
 * suspending the institution takes effect immediately.
 */
class InstitutionContextFilter extends OncePerRequestFilter {

	static final String PATH_PREFIX = "/api/v1/institutions/";

	private final InstitutionAccessResolver accessResolver;

	private final HandlerExceptionResolver exceptionResolver;

	InstitutionContextFilter(InstitutionAccessResolver accessResolver, HandlerExceptionResolver exceptionResolver) {
		this.accessResolver = accessResolver;
		this.exceptionResolver = exceptionResolver;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !request.getRequestURI().startsWith(PATH_PREFIX);
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedUser user)) {
			// Not signed in: let the authorization rules answer 401.
			filterChain.doFilter(request, response);
			return;
		}
		UUID institutionId = institutionIdFrom(request.getRequestURI());
		if (institutionId == null) {
			this.exceptionResolver.resolveException(request, response, null,
					InstitutionAccessResolver.unknownInstitution());
			return;
		}
		try {
			InstitutionContext.<Void, Exception>call(institutionId, () -> {
				InstitutionAccess access;
				try {
					access = this.accessResolver.resolve(user, institutionId);
				}
				catch (RuntimeException ex) {
					this.exceptionResolver.resolveException(request, response, null, ex);
					return null;
				}
				request.setAttribute(InstitutionAccess.REQUEST_ATTRIBUTE, access);
				actAs(user, authentication, access);
				filterChain.doFilter(request, response);
				return null;
			});
		}
		catch (IOException | ServletException | RuntimeException ex) {
			throw ex;
		}
		catch (Exception ex) {
			throw new ServletException(ex);
		}
	}

	/** Adds the user's permissions in this institution, for this request only. */
	private static void actAs(AuthenticatedUser user, Authentication current, InstitutionAccess access) {
		List<GrantedAuthority> authorities = new ArrayList<>(current.getAuthorities());
		access.permissions().forEach((permission) -> authorities.add(new SimpleGrantedAuthority(permission)));
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, authorities));
		SecurityContextHolder.setContext(context);
	}

	/** The id in {@code /api/v1/institutions/{id}/...}, or {@code null} if it is not a real id. */
	static UUID institutionIdFrom(String requestUri) {
		String rest = requestUri.substring(PATH_PREFIX.length());
		int slash = rest.indexOf('/');
		String candidate = (slash >= 0) ? rest.substring(0, slash) : rest;
		try {
			UUID id = UUID.fromString(candidate);
			// UUID.fromString accepts shortened forms; insist on the full 36-character form.
			return (candidate.length() == 36 && !InstitutionContext.NO_INSTITUTION.equals(id)) ? id : null;
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

}
