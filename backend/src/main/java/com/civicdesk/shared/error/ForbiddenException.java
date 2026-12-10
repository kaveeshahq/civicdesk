package com.civicdesk.shared.error;

import org.springframework.http.HttpStatus;

/** The caller is signed in but may not do this. Maps to HTTP 403. */
public class ForbiddenException extends DomainException {

	public ForbiddenException(String code, String message) {
		super(HttpStatus.FORBIDDEN, code, message);
	}

}
