package com.civicdesk.shared.error;

import org.springframework.http.HttpStatus;

/** What was sent is bigger than is accepted, for example an uploaded file. Maps to HTTP 413. */
public class PayloadTooLargeException extends DomainException {

	public PayloadTooLargeException(String code, String message) {
		super(HttpStatus.CONTENT_TOO_LARGE, code, message);
	}

}
