package com.civicdesk;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Starts the whole application against a real PostgreSQL and checks the foundation holds
 * together: it boots, the database roles are split correctly, and only the intended
 * endpoints are open.
 */
@SpringBootTest(properties = { "springdoc.api-docs.enabled=true" })
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class ApplicationSmokeIT {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private Flyway flyway;

	@Test
	void healthEndpointIsOpenAndReportsUp() throws Exception {
		this.mockMvc.perform(get("/actuator/health"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("UP"))
			// Component details (database, disk) are not shown to anonymous callers.
			.andExpect(jsonPath("$.components").doesNotExist());
	}

	@Test
	void otherActuatorEndpointsAreClosed() throws Exception {
		this.mockMvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
		this.mockMvc.perform(get("/actuator/beans")).andExpect(status().isUnauthorized());
	}

	@Test
	void apiPathsAreClosedToAnonymousCallers() throws Exception {
		this.mockMvc.perform(get("/api/v1/platform/institutions"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("auth.unauthenticated"));
	}

	@Test
	void apiDocumentationIsServedWhenSwitchedOn() throws Exception {
		this.mockMvc.perform(get("/v3/api-docs"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.info.title").value("CivicDesk API"));
	}

	@Test
	void applicationConnectsAsTheRestrictedRole() {
		assertThat(this.jdbcTemplate.queryForObject("SELECT current_user", String.class)).isEqualTo("civicdesk_app");
		Boolean elevated = this.jdbcTemplate.queryForObject(
				"SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname = current_user", Boolean.class);
		assertThat(elevated).isFalse();
	}

	@Test
	void applicationRoleCannotChangeTheSchema() {
		assertThatThrownBy(() -> this.jdbcTemplate.execute("CREATE TABLE should_not_be_allowed (id int)"))
			.rootCause()
			.hasMessageContaining("permission denied");
	}

	@Test
	void migrationsRunAsTheOwnerRole() throws Exception {
		DataSource migrationDataSource = this.flyway.getConfiguration().getDataSource();
		try (var connection = migrationDataSource.getConnection();
				var statement = connection.createStatement();
				var result = statement.executeQuery("SELECT current_user")) {
			result.next();
			assertThat(result.getString(1)).isEqualTo("civicdesk_owner");
		}
	}

	@Test
	void databaseIsTheExpectedMajorVersion() {
		String version = this.jdbcTemplate.queryForObject("SHOW server_version", String.class);
		assertThat(version).startsWith("18.");
	}

}
