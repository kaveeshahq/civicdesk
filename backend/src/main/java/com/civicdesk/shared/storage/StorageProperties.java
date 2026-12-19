package com.civicdesk.shared.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How to reach the object storage that keeps uploaded files. Any S3-compatible storage works.
 *
 * @param endpoint where the storage is; leave unset for Amazon S3 itself
 * @param region the region to sign requests for; self-hosted storage usually ignores it
 * @param bucket the one bucket this application keeps its files in
 * @param pathStyleAccess address the bucket as {@code endpoint/bucket} instead of
 * {@code bucket.endpoint}; self-hosted storage usually needs this
 * @param createBucket create the bucket at start-up if it is missing. For local development
 * only: in production the bucket is created by whoever runs the storage, with its backup and
 * retention settings.
 */
@ConfigurationProperties("civicdesk.storage")
record StorageProperties(String endpoint, @DefaultValue("us-east-1") String region, String bucket, String accessKey,
		String secretKey, @DefaultValue("true") boolean pathStyleAccess, @DefaultValue("false") boolean createBucket) {

	/** Never print the secret key, even by accident in a log line. */
	@Override
	public String toString() {
		return "StorageProperties[endpoint=" + this.endpoint + ", region=" + this.region + ", bucket=" + this.bucket
				+ ", accessKey=" + this.accessKey + ", secretKey=<hidden>]";
	}

}
