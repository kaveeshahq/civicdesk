package com.civicdesk.shared.error;

import org.springframework.http.HttpStatus;

/** The caller must sign in first. Maps to HTTP 401. */
public class UnauthenticatedException extends DomainException {

	public UnauthenticatedException(String code, String message) {
		super(HttpStatus.UNAUTHORIZED, code, message);
	}

}
