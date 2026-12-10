package com.civicdesk.shared.security;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Re-reads the signed-in user from the database on every request.
 *
 * <p>A session remembers who signed in, but what that person may do can change while the
 * session is alive: an administrator's grant can be revoked, an account can be disabled.
 * Without this filter such a change would only take effect at the next sign-in. With it, the
 * very next request already runs with the current permissions, and a disabled or deleted
 * account is signed out on the spot.
 */
class CurrentUserRefreshFilter extends OncePerRequestFilter {

	private final UserDetailsService userDetailsService;

	CurrentUserRefreshFilter(UserDetailsService userDetailsService) {
		this.userDetailsService = userDetailsService;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {
		Authentication current = SecurityContextHolder.getContext().getAuthentication();
		if (current != null && current.getPrincipal() instanceof AuthenticatedUser signedIn) {
			AuthenticatedUser fresh = reload(signedIn);
			if (fresh == null) {
				signOut(request);
			}
			else {
				// Replaces the user for this request only. The session keeps who signed in;
				// permissions are always taken from here.
				SecurityContext context = SecurityContextHolder.createEmptyContext();
				context.setAuthentication(
						UsernamePasswordAuthenticationToken.authenticated(fresh, null, fresh.getAuthorities()));
				SecurityContextHolder.setContext(context);
			}
		}
		filterChain.doFilter(request, response);
	}

	/** The account as it is now, or {@code null} if it may no longer be used. */
	private AuthenticatedUser reload(AuthenticatedUser signedIn) {
		try {
			UserDetails details = this.userDetailsService.loadUserByUsername(signedIn.email());
			if (details instanceof AuthenticatedUser fresh && fresh.isEnabled()
					&& fresh.userId().equals(signedIn.userId())) {
				fresh.eraseCredentials();
				return fresh;
			}
			return null;
		}
		catch (UsernameNotFoundException ex) {
			return null;
		}
	}

	private static void signOut(HttpServletRequest request) {
		HttpSession session = request.getSession(false);
		if (session != null) {
			session.invalidate();
		}
		SecurityContextHolder.clearContext();
	}

}
