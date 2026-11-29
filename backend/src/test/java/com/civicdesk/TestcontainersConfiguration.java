package com.civicdesk;

import java.nio.file.Path;

import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

/**
 * Starts a real PostgreSQL for integration tests, set up exactly like the local development
 * database: same image, and the same role-creation script that docker-compose runs.
 *
 * <p>The application under test connects as the restricted {@code civicdesk_app} role and
 * Flyway as {@code civicdesk_owner}, as in every real environment. This is deliberately not
 * a {@code @ServiceConnection}: that would connect both as the container's superuser, and
 * tests would pass even with database privileges or row-level security misconfigured.
 *
 * <p>Import this class into every integration test. Spring reuses the application context,
 * so one container serves the whole test run.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	public static final String POSTGRES_IMAGE = "postgres:18.7";

	private static final String OWNER_PASSWORD = "test-owner-password";

	private static final String APP_PASSWORD = "test-app-password";

	/** Resolved from backend/, which is the working directory when Maven runs the tests. */
	private static final Path ROLE_INIT_SCRIPT = Path.of("..", "infrastructure", "docker", "postgres", "init",
			"01-create-roles.sql");

	@Bean
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse(POSTGRES_IMAGE)).withDatabaseName("civicdesk")
			.withUsername("postgres")
			.withPassword("test-superuser-password")
			.withEnv("CIVICDESK_DB_OWNER_PASSWORD", OWNER_PASSWORD)
			.withEnv("CIVICDESK_DB_APP_PASSWORD", APP_PASSWORD)
			.withCopyFileToContainer(MountableFile.forHostPath(ROLE_INIT_SCRIPT.toAbsolutePath().normalize()),
					"/docker-entrypoint-initdb.d/01-create-roles.sql");
	}

	@Bean
	DynamicPropertyRegistrar databaseProperties(PostgreSQLContainer postgres) {
		return (registry) -> {
			registry.add("spring.datasource.url", postgres::getJdbcUrl);
			registry.add("spring.datasource.username", () -> "civicdesk_app");
			registry.add("spring.datasource.password", () -> APP_PASSWORD);
			registry.add("spring.flyway.user", () -> "civicdesk_owner");
			registry.add("spring.flyway.password", () -> OWNER_PASSWORD);
		};
	}

}
