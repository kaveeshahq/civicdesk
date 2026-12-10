package com.civicdesk.shared.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

/**
 * Signs a user in: checks the credentials and, if they are right, starts a fresh session for
 * that user.
 *
 * <p>"Fresh" matters. Any session the browser already had is thrown away and a new one is
 * issued, and a new CSRF token is handed out in the same response. An attacker who planted a
 * session id or token in the victim's browser before sign-in is left holding values that no
 * longer work.
 */
@Component
public class SessionLogin {

	private final AuthenticationManager authenticationManager;

	private final SecurityContextRepository securityContextRepository;

	private final CsrfTokenRepository csrfTokenRepository;

	SessionLogin(AuthenticationManager authenticationManager, SecurityContextRepository securityContextRepository,
			CsrfTokenRepository csrfTokenRepository) {
		this.authenticationManager = authenticationManager;
		this.securityContextRepository = securityContextRepository;
		this.csrfTokenRepository = csrfTokenRepository;
	}

	/**
	 * @throws AuthenticationException if the email is unknown, the password is wrong, or the
	 * account is disabled; nothing is changed in that case
	 */
	public AuthenticatedUser signIn(String email, String password, HttpServletRequest request,
			HttpServletResponse response) {
		Authentication authentication = this.authenticationManager
			.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(email, password));

		HttpSession previous = request.getSession(false);
		if (previous != null) {
			previous.invalidate();
		}
		this.csrfTokenRepository.saveToken(this.csrfTokenRepository.generateToken(request), request, response);

		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(authentication);
		SecurityContextHolder.setContext(context);
		this.securityContextRepository.saveContext(context, request, response);
		return (AuthenticatedUser) authentication.getPrincipal();
	}

}
