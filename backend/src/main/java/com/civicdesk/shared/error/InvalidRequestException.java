package com.civicdesk.shared.error;

import org.springframework.http.HttpStatus;

/**
 * The request is understood but asks for something that is not offered, for example sorting
 * by a field that cannot be sorted on. Maps to HTTP 400.
 */
public class InvalidRequestException extends DomainException {

	public InvalidRequestException(String code, String message) {
		super(HttpStatus.BAD_REQUEST, code, message);
	}

}
