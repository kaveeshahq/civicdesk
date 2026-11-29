package com.civicdesk.shared.error;

import org.springframework.http.HttpStatus;

/**
 * Base type for business-rule failures that should reach the API client as a problem response.
 *
 * <p>The {@code code} is a stable, machine-readable identifier such as
 * {@code institution.code-already-exists}. Clients may branch on it; the message is for people.
 */
public abstract class DomainException extends RuntimeException {

	private final String code;

	private final HttpStatus status;

	protected DomainException(HttpStatus status, String code, String message) {
		super(message);
		this.status = status;
		this.code = code;
	}

	public String code() {
		return this.code;
	}

	public HttpStatus status() {
		return this.status;
	}

}
