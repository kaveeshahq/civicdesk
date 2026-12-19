package com.civicdesk;

import java.util.List;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/**
 * A real S3-compatible object storage for integration tests: the same image, set up the same
 * way, as the one docker-compose runs for local development. Uploads in tests therefore go
 * through the same client code and the same protocol as real ones.
 *
 * <p>Started together with the test database by {@link PostgresTestDatabase}; one container
 * serves the whole test run.
 */
final class TestObjectStorage {

	static final String IMAGE = "rustfs/rustfs:1.1.0";

	private static final int PORT = 9000;

	private static final String ACCESS_KEY = "civicdesk-test";

	private static final String SECRET_KEY = "test-storage-secret";

	static final GenericContainer<?> CONTAINER = new GenericContainer<>(DockerImageName.parse(IMAGE))
		.withEnv("RUSTFS_VOLUMES", "/data")
		.withEnv("RUSTFS_ADDRESS", "0.0.0.0:" + PORT)
		.withEnv("RUSTFS_CONSOLE_ENABLE", "false")
		.withEnv("RUSTFS_ACCESS_KEY", ACCESS_KEY)
		.withEnv("RUSTFS_SECRET_KEY", SECRET_KEY)
		.withExposedPorts(PORT)
		.waitingFor(Wait.forHttp("/health/ready").forPort(PORT));

	private TestObjectStorage() {
	}

	/** The settings that point the application at this storage, under the names the real environment uses. */
	static List<String> properties() {
		return List.of(
				"CIVICDESK_STORAGE_ENDPOINT=http://" + CONTAINER.getHost() + ":" + CONTAINER.getMappedPort(PORT),
				"CIVICDESK_STORAGE_ACCESS_KEY=" + ACCESS_KEY, "CIVICDESK_STORAGE_SECRET_KEY=" + SECRET_KEY,
				// As in local development, the bucket is made on first start.
				"civicdesk.storage.create-bucket=true");
	}

}
