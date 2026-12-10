package com.civicdesk.identity;

import java.util.Locale;

import com.civicdesk.shared.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A person who can sign in. An account on its own grants nothing. */
@Entity
@Table(name = "user_account")
class UserAccount extends BaseEntity {

	@Column(name = "email", nullable = false, length = 254)
	private String email;

	@Column(name = "display_name", nullable = false, length = 150)
	private String displayName;

	@Column(name = "password_hash", length = 255)
	private String passwordHash;

	@Column(name = "enabled", nullable = false)
	private boolean enabled = true;

	protected UserAccount() {
	}

	static UserAccount create(String email, String displayName, String passwordHash) {
		UserAccount account = new UserAccount();
		account.email = normalizeEmail(email);
		account.displayName = displayName.strip();
		account.passwordHash = passwordHash;
		return account;
	}

	/** Emails are compared and stored in one form: trimmed and lower case. */
	static String normalizeEmail(String email) {
		return email.strip().toLowerCase(Locale.ROOT);
	}

	/**
	 * Gives a password to an account that has none, which is how an invited person completes
	 * their account. An existing password can never be replaced through here.
	 */
	void setInitialPassword(String passwordHash) {
		if (this.passwordHash != null) {
			throw new IllegalStateException("This account already has a password.");
		}
		this.passwordHash = passwordHash;
	}

	String getEmail() {
		return this.email;
	}

	String getDisplayName() {
		return this.displayName;
	}

	String getPasswordHash() {
		return this.passwordHash;
	}

	boolean isEnabled() {
		return this.enabled;
	}

}
