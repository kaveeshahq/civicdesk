package com.civicdesk.shared.security;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * The signed-in person, as the rest of the application sees them. Business modules read the
 * user's id and authorities from here and never need to know how sign-in works.
 */
public final class AuthenticatedUser implements UserDetails, CredentialsContainer {

	private final UUID userId;

	private final String email;

	private final String displayName;

	private String passwordHash;

	private final boolean enabled;

	private final List<GrantedAuthority> authorities;

	public AuthenticatedUser(UUID userId, String email, String displayName, String passwordHash, boolean enabled,
			Collection<String> authorities) {
		this.userId = userId;
		this.email = email;
		this.displayName = displayName;
		this.passwordHash = passwordHash;
		this.enabled = enabled;
		this.authorities = authorities.stream().<GrantedAuthority>map(SimpleGrantedAuthority::new).toList();
	}

	public UUID userId() {
		return this.userId;
	}

	public String email() {
		return this.email;
	}

	public String displayName() {
		return this.displayName;
	}

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return this.authorities;
	}

	@Override
	public String getPassword() {
		return this.passwordHash;
	}

	@Override
	public String getUsername() {
		return this.email;
	}

	@Override
	public boolean isEnabled() {
		return this.enabled;
	}

	/** Called by Spring Security once sign-in has succeeded, so the hash is not kept in memory. */
	@Override
	public void eraseCredentials() {
		this.passwordHash = null;
	}

	@Override
	public String toString() {
		return "AuthenticatedUser[userId=" + this.userId + "]";
	}

}
