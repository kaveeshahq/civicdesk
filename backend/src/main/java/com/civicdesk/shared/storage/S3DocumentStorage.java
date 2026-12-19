package com.civicdesk.shared.storage;

import java.io.InputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Exception;

import org.springframework.beans.factory.SmartInitializingSingleton;

/**
 * Keeps files in an S3-compatible object storage, all in one bucket.
 *
 * <p>The bucket is checked once, when the application starts. If the storage cannot be
 * reached or the bucket is missing, the application refuses to start, so a wrong address or
 * key is found at once and not by the first person who uploads a letter.
 */
class S3DocumentStorage implements DocumentStorage, SmartInitializingSingleton {

	private static final Logger log = LoggerFactory.getLogger(S3DocumentStorage.class);

	private final S3Client client;

	private final String bucket;

	private final boolean createBucket;

	S3DocumentStorage(S3Client client, StorageProperties properties) {
		this.client = client;
		this.bucket = properties.bucket();
		this.createBucket = properties.createBucket();
	}

	@Override
	public void afterSingletonsInstantiated() {
		try {
			this.client.headBucket((request) -> request.bucket(this.bucket));
		}
		catch (S3Exception ex) {
			if (ex.statusCode() != 404) {
				throw unusable(ex);
			}
			if (!this.createBucket) {
				throw new IllegalStateException("The file storage has no bucket named '" + this.bucket
						+ "'. Create it, or point civicdesk.storage.bucket at the right one.", ex);
			}
			this.client.createBucket((request) -> request.bucket(this.bucket));
			log.info("Created the file storage bucket '{}'", this.bucket);
		}
		catch (SdkException ex) {
			throw unusable(ex);
		}
	}

	private static IllegalStateException unusable(SdkException ex) {
		return new IllegalStateException("The file storage could not be reached or refused the configured"
				+ " access key. Check the civicdesk.storage settings. Cause: " + ex.getMessage(), ex);
	}

	@Override
	public void store(String key, byte[] content, String contentType) {
		try {
			this.client.putObject((request) -> request.bucket(this.bucket).key(key).contentType(contentType),
					RequestBody.fromBytes(content));
		}
		catch (SdkException ex) {
			throw new DocumentStorageException("Could not store the file " + key, ex);
		}
	}

	@Override
	public InputStream open(String key) {
		try {
			return this.client.getObject((request) -> request.bucket(this.bucket).key(key));
		}
		catch (SdkException ex) {
			throw new DocumentStorageException("Could not read the file " + key, ex);
		}
	}

}
