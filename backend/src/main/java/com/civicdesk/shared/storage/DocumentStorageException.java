package com.civicdesk.shared.storage;

/** The file storage failed, or does not hold a file it was asked for. */
public class DocumentStorageException extends RuntimeException {

	public DocumentStorageException(String message, Throwable cause) {
		super(message, cause);
	}

}
