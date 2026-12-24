package com.civicdesk.identity;

import java.time.Duration;
import java.util.UUID;

import com.civicdesk.shared.audit.PlatformAuditAction;
import com.civicdesk.shared.audit.PlatformAuditEntry;
import com.civicdesk.shared.audit.PlatformAuditTrail;
import com.civicdesk.shared.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.LogoutSuccessEvent;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Writes signing in and out into the platform's audit log, with where the request came from.
 *
 * <p>An attempt that names an address no account has is recorded without the address. People
 * type passwords into the wrong box, and what was typed there is nobody's to keep.
 */
@Component
class SignInAudit {

	private final PlatformAuditTrail audit;

	private final UserAccountRepository accounts;

	SignInAudit(PlatformAuditTrail audit, UserAccountRepository accounts) {
		this.audit = audit;
		this.accounts = accounts;
	}

	void signedIn(AuthenticatedUser user, HttpServletRequest request) {
		this.audit.record(PlatformAuditEntry.account(PlatformAuditAction.SIGNED_IN, user.userId(), user.userId(),
				user.email(), "Signed in", request.getRemoteAddr()));
	}

	/** @param email the address that was given, already normalised */
	void failed(String email, HttpServletRequest request) {
		attempt(PlatformAuditAction.SIGN_IN_FAILED, email, "Sign-in failed", request);
	}

	/** Too many wrong passwords: further attempts for this address are turned away for a while. */
	void blocked(String email, Duration wait, HttpServletRequest request) {
		long minutes = Math.max(1, wait.plusSeconds(59).toMinutes());
		String time = minutes + ((minutes == 1) ? " minute" : " minutes");
		attempt(PlatformAuditAction.SIGN_IN_BLOCKED, email,
				"Sign-in blocked for " + time + " after too many failed attempts", request);
	}

	private void attempt(PlatformAuditAction action, String email, String what, HttpServletRequest request) {
		UUID accountId = this.accounts.findByEmail(email).map(UserAccount::getId).orElse(null);
		String summary = (accountId != null) ? what + " for " + email
				: what + " for an address that has no account";
		this.audit.record(PlatformAuditEntry.account(action, null, accountId, (accountId != null) ? email : null,
				summary, request.getRemoteAddr()));
	}

	/** Signing out is done by the security filter, which announces it. */
	@EventListener
	void signedOut(LogoutSuccessEvent event) {
		if (event.getAuthentication().getPrincipal() instanceof AuthenticatedUser user) {
			String address = (RequestContextHolder
				.getRequestAttributes() instanceof ServletRequestAttributes attributes)
						? attributes.getRequest().getRemoteAddr() : null;
			this.audit.record(PlatformAuditEntry.account(PlatformAuditAction.SIGNED_OUT, user.userId(), user.userId(),
					user.email(), "Signed out", address));
		}
	}

}
