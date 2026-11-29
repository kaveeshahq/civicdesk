package com.civicdesk.shared.error;

import org.springframework.http.HttpStatus;

/**
 * The request is valid but cannot be applied to the current state of the resource, for example
 * a duplicate code, a stale version or a status transition that is not allowed. Maps to HTTP 409.
 */
public class ConflictException extends DomainException {

	public ConflictException(String code, String message) {
		super(HttpStatus.CONFLICT, code, message);
	}

}
