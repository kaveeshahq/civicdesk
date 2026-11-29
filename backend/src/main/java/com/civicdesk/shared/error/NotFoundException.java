package com.civicdesk.shared.error;

import org.springframework.http.HttpStatus;

/** The requested resource does not exist, or is not visible to the caller. Maps to HTTP 404. */
public class NotFoundException extends DomainException {

	public NotFoundException(String code, String message) {
		super(HttpStatus.NOT_FOUND, code, message);
	}

}
