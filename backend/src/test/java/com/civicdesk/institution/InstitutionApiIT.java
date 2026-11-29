package com.civicdesk.institution;

import java.util.UUID;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestData;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Institution management end to end: real sign-in, real database. Each test signs in as the
 * Platform Administrator that the application created at startup.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class InstitutionApiIT {

	private static final String BASE = InstitutionController.BASE_PATH;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	private static RequestPostProcessor admin() {
		return httpBasic(PostgresTestDatabase.ADMIN_EMAIL, PostgresTestDatabase.ADMIN_PASSWORD);
	}

	private ResultActions asAdmin(MockHttpServletRequestBuilder request) throws Exception {
		return this.mockMvc.perform(request.with(admin()).contentType(MediaType.APPLICATION_JSON));
	}

	private static String body(String code, String name) {
		return """
				{"code": "%s", "name": "%s", "type": "STATUTORY_BODY"}
				""".formatted(code, name);
	}

	private String createInstitution(String code) throws Exception {
		String response = asAdmin(post(BASE).content(body(code, "Institution " + code)))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(response, "$.id");
	}

	// --- the whole life of an institution ---------------------------------------------------

	@Test
	void anInstitutionCanBeTakenThroughItsWholeLife() throws Exception {
		String code = TestData.uniqueInstitutionCode();
		UUID adminId = TestData.adminId(this.jdbcTemplate);

		String created = asAdmin(post(BASE).content("""
				{"code": "%s", "name": "Bureau of Rehabilitation", "nameSi": "පුනරුත්ථාපන කාර්යාංශය",
				 "nameTa": "புனர்வாழ்வு பணியகம்", "type": "STATUTORY_BODY",
				 "contactEmail": "info@bor.example", "contactPhone": "011 2 345 678", "address": "Colombo"}
				""".formatted(code.toLowerCase())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.code").value(code))
			.andExpect(jsonPath("$.status").value("PENDING"))
			.andExpect(jsonPath("$.nameSi").value("පුනරුත්ථාපන කාර්යාංශය"))
			.andExpect(jsonPath("$.nameTa").value("புனர்வாழ்வு பணியகம்"))
			.andExpect(jsonPath("$.version").value(0))
			.andExpect(jsonPath("$.createdAt").isNotEmpty())
			.andReturn()
			.getResponse()
			.getContentAsString();
		String id = JsonPath.read(created, "$.id");

		asAdmin(get(BASE + "/" + id)).andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Bureau of Rehabilitation"))
			.andExpect(jsonPath("$.contactEmail").value("info@bor.example"));

		asAdmin(post(BASE + "/" + id + "/activate")).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("ACTIVE"))
			.andExpect(jsonPath("$.version").value(1));
		asAdmin(post(BASE + "/" + id + "/suspend").content("{\"reason\": \"Annual audit\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("SUSPENDED"));
		asAdmin(post(BASE + "/" + id + "/reinstate")).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("ACTIVE"));
		asAdmin(post(BASE + "/" + id + "/deactivate").content("{\"reason\": \"Merged into the Ministry\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DEACTIVATED"));

		// Every change is on record, in order, with who did it and why.
		asAdmin(get(BASE + "/" + id + "/status-history")).andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(4)))
			.andExpect(jsonPath("$[0].fromStatus").value("PENDING"))
			.andExpect(jsonPath("$[0].toStatus").value("ACTIVE"))
			.andExpect(jsonPath("$[1].toStatus").value("SUSPENDED"))
			.andExpect(jsonPath("$[1].reason").value("Annual audit"))
			.andExpect(jsonPath("$[2].fromStatus").value("SUSPENDED"))
			.andExpect(jsonPath("$[2].toStatus").value("ACTIVE"))
			.andExpect(jsonPath("$[3].toStatus").value("DEACTIVATED"))
			.andExpect(jsonPath("$[3].reason").value("Merged into the Ministry"))
			.andExpect(jsonPath("$[3].changedBy").value(adminId.toString()))
			.andExpect(jsonPath("$[3].changedAt").isNotEmpty());

		// The record names the administrator as its creator and last editor.
		assertThat(this.jdbcTemplate.queryForMap("SELECT created_by, updated_by FROM institution WHERE id = ?",
				UUID.fromString(id)))
			.containsEntry("created_by", adminId)
			.containsEntry("updated_by", adminId);
	}

	// --- lifecycle rules --------------------------------------------------------------------

	@Test
	void deactivationIsPermanent() throws Exception {
		String id = createInstitution(TestData.uniqueInstitutionCode());
		asAdmin(post(BASE + "/" + id + "/deactivate").content("{\"reason\": \"Created by mistake\"}"))
			.andExpect(status().isOk());

		for (String action : new String[] { "activate", "reinstate" }) {
			asAdmin(post(BASE + "/" + id + "/" + action)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("institution.invalid-status-transition"));
		}
		asAdmin(post(BASE + "/" + id + "/suspend").content("{\"reason\": \"x\"}")).andExpect(status().isConflict());
		asAdmin(post(BASE + "/" + id + "/deactivate").content("{\"reason\": \"x\"}")).andExpect(status().isConflict());
		asAdmin(put(BASE + "/" + id)
			.content("{\"code\": \"NEWCODE\", \"name\": \"Renamed\", \"type\": \"OTHER\", \"version\": 1}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("institution.deactivated"));

		asAdmin(get(BASE + "/" + id)).andExpect(jsonPath("$.status").value("DEACTIVATED"));
		asAdmin(get(BASE + "/" + id + "/status-history")).andExpect(jsonPath("$", hasSize(1)));
	}

	@Test
	void actionsThatDoNotFitTheCurrentStatusAreRefusedAndLeaveNoHistory() throws Exception {
		String id = createInstitution(TestData.uniqueInstitutionCode());

		// PENDING: cannot be suspended or reinstated.
		asAdmin(post(BASE + "/" + id + "/suspend").content("{\"reason\": \"x\"}")).andExpect(status().isConflict());
		asAdmin(post(BASE + "/" + id + "/reinstate")).andExpect(status().isConflict());

		asAdmin(post(BASE + "/" + id + "/activate")).andExpect(status().isOk());

		// ACTIVE: cannot be activated again or reinstated.
		asAdmin(post(BASE + "/" + id + "/activate")).andExpect(status().isConflict());
		asAdmin(post(BASE + "/" + id + "/reinstate")).andExpect(status().isConflict());

		asAdmin(post(BASE + "/" + id + "/suspend").content("{\"reason\": \"x\"}")).andExpect(status().isOk());

		// SUSPENDED: "activate" is for new institutions; a suspended one is reinstated.
		asAdmin(post(BASE + "/" + id + "/activate")).andExpect(status().isConflict());
		asAdmin(post(BASE + "/" + id + "/suspend").content("{\"reason\": \"x\"}")).andExpect(status().isConflict());

		asAdmin(get(BASE + "/" + id)).andExpect(jsonPath("$.status").value("SUSPENDED"));
		asAdmin(get(BASE + "/" + id + "/status-history")).andExpect(jsonPath("$", hasSize(2)));
	}

	// --- code rules -------------------------------------------------------------------------

	@Test
	void aCodeCanBeUsedOnlyOnce() throws Exception {
		String code = TestData.uniqueInstitutionCode();
		createInstitution(code);

		asAdmin(post(BASE).content(body(code, "Another institution"))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("institution.code-already-exists"));
		// The same code in another letter case is still the same code.
		asAdmin(post(BASE).content(body(code.toLowerCase(), "Another institution"))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("institution.code-already-exists"));
	}

	@Test
	void codeCanBeCorrectedWhilePendingButIsLockedAfterActivation() throws Exception {
		String id = createInstitution(TestData.uniqueInstitutionCode());
		String corrected = TestData.uniqueInstitutionCode();

		asAdmin(put(BASE + "/" + id).content("""
				{"code": "%s", "name": "Corrected name", "type": "HOSPITAL", "version": 0}
				""".formatted(corrected))).andExpect(status().isOk())
			.andExpect(jsonPath("$.code").value(corrected))
			.andExpect(jsonPath("$.name").value("Corrected name"))
			.andExpect(jsonPath("$.type").value("HOSPITAL"))
			.andExpect(jsonPath("$.status").value("PENDING"))
			.andExpect(jsonPath("$.version").value(1));

		asAdmin(post(BASE + "/" + id + "/activate")).andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(2));

		asAdmin(put(BASE + "/" + id).content("""
				{"code": "%s", "name": "Corrected name", "type": "HOSPITAL", "version": 2}
				""".formatted(TestData.uniqueInstitutionCode()))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("institution.code-locked"));

		// Other details can still be edited, as long as the code is left alone.
		asAdmin(put(BASE + "/" + id).content("""
				{"code": "%s", "name": "Renamed after activation", "type": "HOSPITAL", "version": 2}
				""".formatted(corrected))).andExpect(status().isOk())
			.andExpect(jsonPath("$.code").value(corrected))
			.andExpect(jsonPath("$.name").value("Renamed after activation"))
			.andExpect(jsonPath("$.status").value("ACTIVE"));
	}

	@Test
	void aCodeCannotBeChangedToOneThatIsTaken() throws Exception {
		String taken = TestData.uniqueInstitutionCode();
		createInstitution(taken);
		String id = createInstitution(TestData.uniqueInstitutionCode());

		asAdmin(put(BASE + "/" + id).content("""
				{"code": "%s", "name": "Name", "type": "OTHER", "version": 0}
				""".formatted(taken))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("institution.code-already-exists"));
	}

	// --- concurrent edits -------------------------------------------------------------------

	@Test
	void anUpdateBasedOnAnOutOfDateCopyIsRefused() throws Exception {
		String code = TestData.uniqueInstitutionCode();
		String id = createInstitution(code);
		String update = """
				{"code": "%s", "name": "%%s", "type": "OTHER", "version": 0}
				""".formatted(code);

		asAdmin(put(BASE + "/" + id).content(update.formatted("First editor"))).andExpect(status().isOk());

		// A second editor, still holding version 0, must not overwrite the first editor's change.
		asAdmin(put(BASE + "/" + id).content(update.formatted("Second editor"))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("institution.stale-version"));
		asAdmin(get(BASE + "/" + id)).andExpect(jsonPath("$.name").value("First editor"));
	}

	// --- finding ----------------------------------------------------------------------------

	@Test
	void institutionsCanBeSearchedAndFiltered() throws Exception {
		String marker = TestData.uniqueInstitutionCode().substring(2);
		String pendingCode = TestData.uniqueInstitutionCode();
		String activeCode = TestData.uniqueInstitutionCode();
		asAdmin(post(BASE).content(body(pendingCode, "Alpha " + marker))).andExpect(status().isCreated());
		String activeResponse = asAdmin(post(BASE).content(body(activeCode, "Beta " + marker)))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		String activeId = JsonPath.read(activeResponse, "$.id");
		asAdmin(post(BASE + "/" + activeId + "/activate")).andExpect(status().isOk());

		// By text in the name, in any letter case, sorted by name.
		asAdmin(get(BASE).param("q", marker.toLowerCase())).andExpect(status().isOk())
			.andExpect(jsonPath("$.content", hasSize(2)))
			.andExpect(jsonPath("$.content[0].name").value("Alpha " + marker))
			.andExpect(jsonPath("$.content[1].name").value("Beta " + marker))
			.andExpect(jsonPath("$.page.totalElements").value(2));

		// By text in the code.
		asAdmin(get(BASE).param("q", activeCode)).andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].id").value(activeId));

		// By status, combined with text.
		asAdmin(get(BASE).param("q", marker).param("status", "ACTIVE")).andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].code").value(activeCode));

		// Sorted the other way round, one per page.
		asAdmin(get(BASE).param("q", marker).param("sort", "name,desc").param("size", "1"))
			.andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].name").value("Beta " + marker))
			.andExpect(jsonPath("$.page.totalPages").value(2));
	}

	@Test
	void searchTextIsMatchedLiterally() throws Exception {
		createInstitution(TestData.uniqueInstitutionCode());

		// "%" and "_" mean "anything" in SQL; here they must only match themselves.
		asAdmin(get(BASE).param("q", "%")).andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(0)));
		asAdmin(get(BASE).param("q", "______")).andExpect(jsonPath("$.content", hasSize(0)));
	}

	@Test
	void sortingByAFieldThatIsNotOfferedIsRefused() throws Exception {
		asAdmin(get(BASE).param("sort", "createdBy")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
	}

	@Test
	void anUnknownInstitutionIsNotFound() throws Exception {
		String unknown = BASE + "/" + UUID.randomUUID();

		asAdmin(get(unknown)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		asAdmin(post(unknown + "/activate")).andExpect(status().isNotFound());
		asAdmin(get(unknown + "/status-history")).andExpect(status().isNotFound());
	}

	// --- who may use it ---------------------------------------------------------------------

	@Test
	void nobodyGetsInWithoutValidCredentials() throws Exception {
		this.mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
		this.mockMvc.perform(get(BASE).with(httpBasic(PostgresTestDatabase.ADMIN_EMAIL, "wrong-password")))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("auth.unauthenticated"));
		this.mockMvc.perform(get(BASE).with(httpBasic("nobody@civicdesk.test", "whatever-password")))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void theEmailIsNotCaseSensitiveAtSignIn() throws Exception {
		this.mockMvc
			.perform(get(BASE)
				.with(httpBasic(PostgresTestDatabase.ADMIN_EMAIL.toUpperCase(), PostgresTestDatabase.ADMIN_PASSWORD)))
			.andExpect(status().isOk());
	}

	@Test
	void anOrdinaryAccountIsNotAPlatformAdministrator() throws Exception {
		String email = newAccount(true);

		this.mockMvc.perform(get(BASE).with(httpBasic(email, "ordinary-user-password")))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.forbidden"));
		this.mockMvc
			.perform(post(BASE).with(httpBasic(email, "ordinary-user-password"))
				.contentType(MediaType.APPLICATION_JSON)
				.content(body(TestData.uniqueInstitutionCode(), "Should not exist")))
			.andExpect(status().isForbidden());
	}

	@Test
	void aRevokedAdministratorLosesAccessImmediately() throws Exception {
		String email = newAccount(true);
		UUID userId = this.jdbcTemplate.queryForObject("SELECT id FROM user_account WHERE email = ?", UUID.class,
				email);
		UUID adminId = TestData.adminId(this.jdbcTemplate);
		this.jdbcTemplate.update("INSERT INTO platform_admin (user_id, granted_by) VALUES (?, ?)", userId, adminId);

		this.mockMvc.perform(get(BASE).with(httpBasic(email, "ordinary-user-password"))).andExpect(status().isOk());

		this.jdbcTemplate.update("UPDATE platform_admin SET revoked_at = now(), revoked_by = ? WHERE user_id = ?",
				adminId, userId);

		this.mockMvc.perform(get(BASE).with(httpBasic(email, "ordinary-user-password")))
			.andExpect(status().isForbidden());
	}

	@Test
	void aDisabledAccountCannotSignIn() throws Exception {
		String email = newAccount(false);

		this.mockMvc.perform(get(BASE).with(httpBasic(email, "ordinary-user-password")))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void passwordsAreNeverReturnedOrStoredInTheClear() throws Exception {
		String stored = this.jdbcTemplate.queryForObject("SELECT password_hash FROM user_account WHERE email = ?",
				String.class, PostgresTestDatabase.ADMIN_EMAIL);

		assertThat(stored).startsWith("{bcrypt}").doesNotContain(PostgresTestDatabase.ADMIN_PASSWORD);
	}

	/** Creates an account with no platform-administrator grant and returns its email. */
	private String newAccount(boolean enabled) {
		String email = "user-" + UUID.randomUUID() + "@civicdesk.test";
		this.jdbcTemplate.update(
				"INSERT INTO user_account (email, display_name, password_hash, enabled) VALUES (?, ?, ?, ?)", email,
				"Ordinary User", this.passwordEncoder.encode("ordinary-user-password"), enabled);
		return email;
	}

}
