package com.civicdesk;

import java.nio.file.Path;

import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Starts what the application needs to run in integration tests: a real PostgreSQL, set up
 * exactly like the local development database (same image, and the same role-creation script
 * that docker-compose runs), and the file storage described in {@link TestObjectStorage}.
 *
 * <p>The application under test connects as the restricted {@code civicdesk_app} role and
 * Flyway as {@code civicdesk_owner}, as in every real environment. This is deliberately not
 * a {@code @ServiceConnection}: that would connect both as the container's superuser, and
 * tests would pass even with database privileges or row-level security misconfigured.
 *
 * <p>Use it on an integration test with
 * {@code @ContextConfiguration(initializers = PostgresTestDatabase.class)}. One container of
 * each is
 * started for the whole test run and removed when the JVM exits. Because every test shares
 * that one database and the application role cannot delete rows, tests create their own
 * uniquely named data instead of assuming an empty table.
 *
 * <p>The connection settings are supplied under the same names the real environment uses
 * ({@code CIVICDESK_DB_URL} and so on), so the tests also exercise {@code application.yml}.
 * They are added before the application context is built, because Spring Boot reads them
 * while deciding which auto-configuration applies.
 */
public class PostgresTestDatabase implements ApplicationContextInitializer<ConfigurableApplicationContext> {

	public static final String POSTGRES_IMAGE = "postgres:18.7";

	/** The Platform Administrator that the application creates on first start in tests. */
	public static final String ADMIN_EMAIL = "admin@civicdesk.test";

	public static final String ADMIN_PASSWORD = "test-admin-password";

	private static final String OWNER_PASSWORD = "test-owner-password";

	private static final String APP_PASSWORD = "test-app-password";

	/** Resolved from backend/, which is the working directory when Maven runs the tests. */
	private static final Path ROLE_INIT_SCRIPT = Path.of("..", "infrastructure", "docker", "postgres", "init",
			"01-create-roles.sql");

	private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse(POSTGRES_IMAGE))
		.withDatabaseName("civicdesk")
		.withUsername("postgres")
		.withPassword("test-superuser-password")
		.withEnv("CIVICDESK_DB_OWNER_PASSWORD", OWNER_PASSWORD)
		.withEnv("CIVICDESK_DB_APP_PASSWORD", APP_PASSWORD)
		.withCopyFileToContainer(MountableFile.forHostPath(ROLE_INIT_SCRIPT.toAbsolutePath().normalize()),
				"/docker-entrypoint-initdb.d/01-create-roles.sql");

	@Override
	public void initialize(ConfigurableApplicationContext applicationContext) {
		startOnce();
		TestPropertyValues
			.of("CIVICDESK_DB_URL=" + POSTGRES.getJdbcUrl(), "CIVICDESK_DB_APP_PASSWORD=" + APP_PASSWORD,
					"CIVICDESK_DB_OWNER_PASSWORD=" + OWNER_PASSWORD,
					"CIVICDESK_BOOTSTRAP_PLATFORM_ADMIN_EMAIL=" + ADMIN_EMAIL,
					"CIVICDESK_BOOTSTRAP_PLATFORM_ADMIN_PASSWORD=" + ADMIN_PASSWORD,
					// Tests take the daily look at what is waiting themselves, when they mean to.
					"CIVICDESK_REMINDERS_CRON=-",
					// Adds a table that exists only in tests, used to prove institution isolation.
					"spring.flyway.locations=classpath:db/migration,classpath:db/test-migration")
			.and(TestObjectStorage.properties().toArray(String[]::new))
			.applyTo(applicationContext.getEnvironment());
	}

	private static synchronized void startOnce() {
		if (!POSTGRES.isRunning() || !TestObjectStorage.CONTAINER.isRunning()) {
			// Side by side, so the second one costs no extra waiting.
			Startables.deepStart(POSTGRES, TestObjectStorage.CONTAINER).join();
		}
	}

}
