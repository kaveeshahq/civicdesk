package com.civicdesk.shared.storage;

import java.io.InputStream;

/**
 * Where the contents of uploaded files are kept. The database holds what is known about a
 * file (its name, size, who uploaded it and which record it belongs to); this holds the bytes.
 *
 * <p>A file is found by its key, which the module that stored it chooses and remembers. Keys
 * never leave the application: files are handed out only through an endpoint that has first
 * checked the caller may have them. Nothing here can remove a file.
 */
public interface DocumentStorage {

	/**
	 * Stores a file under the given key.
	 * @throws DocumentStorageException if the storage could not take it
	 */
	void store(String key, byte[] content, String contentType);

	/**
	 * Opens a stored file for reading. The caller closes the stream.
	 * @throws DocumentStorageException if there is no such file or the storage cannot be reached
	 */
	InputStream open(String key);

}
