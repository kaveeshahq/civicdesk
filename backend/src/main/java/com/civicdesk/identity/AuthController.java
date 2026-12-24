package com.civicdesk.identity;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import com.civicdesk.shared.error.DomainException;
import com.civicdesk.shared.security.AuthenticatedUser;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.SecurityConfig;
import com.civicdesk.shared.security.SessionLogin;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.DeferredCsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sign-in for people using the application.
 *
 * <p>A client first fetches a CSRF token, then signs in, then sends the token with every
 * request that changes something. The token is replaced at sign-in, so a client should read
 * it from the {@code XSRF-TOKEN} cookie each time rather than remember an old one. Signing
 * out is handled by the security filter chain at {@code POST /api/v1/auth/logout}, so it has
 * no method here.
 */
@RestController
@Tag(name = "Sign-in", description = "Signing in and out, and finding out who is signed in")
class AuthController {

	private final SessionLogin sessionLogin;

	private final LoginThrottle throttle;

	private final SignInAudit audit;

	AuthController(SessionLogin sessionLogin, LoginThrottle throttle, SignInAudit audit) {
		this.sessionLogin = sessionLogin;
		this.throttle = throttle;
		this.audit = audit;
	}

	@GetMapping(SecurityConfig.CSRF_PATH)
	@Operation(summary = "Get a CSRF token. Send it in the named header with every POST and PUT.")
	public CsrfTokenResponse csrf(HttpServletRequest request) {
		// The token is taken from where the security filter put it, in its plain form: the
		// same value as the XSRF-TOKEN cookie, which is what the header must carry. (Asking
		// Spring for a CsrfToken argument instead yields a scrambled form meant for HTML
		// forms, which is not accepted in the header.)
		DeferredCsrfToken deferred = (DeferredCsrfToken) request.getAttribute(DeferredCsrfToken.class.getName());
		CsrfToken token = deferred.get();
		return new CsrfTokenResponse(token.getHeaderName(), token.getToken());
	}

	@PostMapping(SecurityConfig.LOGIN_PATH)
	@Operation(summary = "Sign in with email and password. Starts a session held in a cookie.")
	public CurrentUserResponse login(@Valid @RequestBody LoginRequest login, HttpServletRequest request,
			HttpServletResponse response) {
		String email = UserAccount.normalizeEmail(login.email());
		Optional<Duration> blocked = this.throttle.blockedFor(email);
		if (blocked.isPresent()) {
			throw new TooManyLoginAttemptsException(blocked.get());
		}
		try {
			AuthenticatedUser user = this.sessionLogin.signIn(email, login.password(), request, response);
			this.throttle.recordSuccess(email);
			this.audit.signedIn(user, request);
			return CurrentUserResponse.from(user);
		}
		catch (AuthenticationServiceException ex) {
			// Sign-in could not be checked at all (for example the database is unreachable).
			// That is a server fault, not a wrong password.
			throw new IllegalStateException("Sign-in could not be processed", ex);
		}
		catch (AuthenticationException ex) {
			this.throttle.recordFailure(email);
			this.audit.failed(email, request);
			// Said once, when the address is locked. The attempts turned away while it stays
			// locked are not written down one by one: that would let anyone fill the log.
			this.throttle.blockedFor(email).ifPresent((wait) -> this.audit.blocked(email, wait, request));
			throw new InvalidCredentialsException();
		}
	}

	@GetMapping(SecurityConfig.CURRENT_USER_PATH)
	@Operation(summary = "The signed-in user.")
	public CurrentUserResponse me(@AuthenticationPrincipal AuthenticatedUser user) {
		return CurrentUserResponse.from(user);
	}

	record LoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 200) String password) {

		/** Never print the password, even by accident in a log line. */
		@Override
		public String toString() {
			return "LoginRequest[email=" + this.email + ", password=<hidden>]";
		}

	}

	record CsrfTokenResponse(String headerName, String token) {
	}

	record CurrentUserResponse(UUID id, String email, String displayName, boolean platformAdministrator) {

		static CurrentUserResponse from(AuthenticatedUser user) {
			boolean platformAdministrator = user.getAuthorities()
				.stream()
				.anyMatch((authority) -> Authorities.PLATFORM_INSTITUTION_MANAGE.equals(authority.getAuthority()));
			return new CurrentUserResponse(user.userId(), user.email(), user.displayName(), platformAdministrator);
		}

	}

	/**
	 * One answer for an unknown email, a wrong password and a disabled account, so the
	 * response does not reveal which of them it was.
	 */
	static class InvalidCredentialsException extends DomainException {

		InvalidCredentialsException() {
			super(HttpStatus.UNAUTHORIZED, "auth.invalid-credentials", "The email or password is incorrect.");
		}

	}

	static class TooManyLoginAttemptsException extends DomainException {

		TooManyLoginAttemptsException(Duration wait) {
			super(HttpStatus.TOO_MANY_REQUESTS, "auth.too-many-attempts",
					"Too many failed sign-in attempts. Try again in " + Math.max(1, wait.toMinutes() + 1)
							+ " minute(s).");
		}

	}

}
