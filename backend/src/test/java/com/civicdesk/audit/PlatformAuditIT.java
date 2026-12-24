package com.civicdesk.audit;

import java.util.List;

import com.civicdesk.TestSessions;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;

import static com.civicdesk.TestCsrf.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The platform's own audit log: signing in and out, and what Platform Administrators do. The
 * tests share one database with every other test, so each asks for the lines about its own
 * account or institution.
 */
class PlatformAuditIT extends AuditScenario {

	private static final String LOG = "/api/v1/platform/audit-log";

	/** The platform's log about one account or institution, oldest first. */
	private ResultActions platformLog(String query) throws Exception {
		return as(platformAdministrator(), get(LOG + "?size=200&sort=occurredAt,asc&" + query))
			.andExpect(status().isOk());
	}

	private List<String> platformLogged(String query, String field) throws Exception {
		return JsonPath.read(platformLog(query).andReturn().getResponse().getContentAsString(),
				"$.content[*]." + field);
	}

	private ResultActions signIn(String email, String password) throws Exception {
		return this.mockMvc.perform(post("/api/v1/auth/login").with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(TestSessions.credentials(email, password)));
	}

	private String about(String reference) {
		return "reference=" + reference;
	}

	@Test
	void signingInAndOutAreWrittenDownWithWhereTheRequestCameFrom() throws Exception {
		String email = this.staff.email();
		as(this.staff, post("/api/v1/auth/logout")).andExpect(status().isNoContent());

		assertThat(platformLogged(about(email), "action")).containsExactly("SIGNED_IN", "SIGNED_OUT");
		platformLog(about(email)).andExpect(jsonPath("$.content[0].summary").value("Signed in"))
			.andExpect(jsonPath("$.content[0].actor.email").value(email))
			.andExpect(jsonPath("$.content[0].actor.displayName").value("Sunil Fernando"))
			.andExpect(jsonPath("$.content[0].subject.type").value("ACCOUNT"))
			.andExpect(jsonPath("$.content[0].subject.reference").value(email))
			.andExpect(jsonPath("$.content[0].ipAddress").value("127.0.0.1"))
			.andExpect(jsonPath("$.content[1].summary").value("Signed out"))
			.andExpect(jsonPath("$.content[1].actor.email").value(email))
			.andExpect(jsonPath("$.content[1].ipAddress").value("127.0.0.1"));
	}

	@Test
	void aWrongPasswordIsWrittenDownAgainstTheAccountAndByNobody() throws Exception {
		String email = this.officer.email();
		signIn(email, "not-the-password-1").andExpect(status().isUnauthorized());

		assertThat(platformLogged(about(email), "action")).containsExactly("SIGNED_IN", "SIGN_IN_FAILED");
		platformLog(about(email) + "&action=SIGN_IN_FAILED")
			.andExpect(jsonPath("$.content[0].summary").value("Sign-in failed for " + email))
			.andExpect(jsonPath("$.content[0].actor").value(nullValue()))
			.andExpect(jsonPath("$.content[0].subject.reference").value(email))
			.andExpect(jsonPath("$.content[0].ipAddress").value("127.0.0.1"));
	}

	@Test
	void whatWasTypedForAnAddressNoAccountHasIsNotKept() throws Exception {
		String typed = "my-password-typed-in-the-wrong-box@nowhere.test";
		signIn(typed, "whatever-it-was-1").andExpect(status().isUnauthorized());

		assertThat(platformLogged(about(typed), "action")).isEmpty();
		as(platformAdministrator(), get(LOG + "?action=SIGN_IN_FAILED&size=1"))
			.andExpect(jsonPath("$.content[0].summary").value("Sign-in failed for an address that has no account"))
			.andExpect(jsonPath("$.content[0].subject").value(nullValue()))
			.andExpect(jsonPath("$.content[0].actor").value(nullValue()));
	}

	@Test
	void aLockedAddressIsWrittenDownOnceAndNotForEveryAttemptTurnedAway() throws Exception {
		String email = this.staff.email();
		for (int attempt = 0; attempt < 5; attempt++) {
			signIn(email, "not-the-password-1").andExpect(status().isUnauthorized());
		}
		for (int attempt = 0; attempt < 3; attempt++) {
			signIn(email, "not-the-password-1").andExpect(status().isTooManyRequests());
		}

		assertThat(platformLogged(about(email) + "&action=SIGN_IN_FAILED", "action")).hasSize(5);
		assertThat(platformLogged(about(email) + "&action=SIGN_IN_BLOCKED", "summary"))
			.containsExactly("Sign-in blocked for 15 minutes after too many failed attempts for " + email);
	}

	@Test
	void whatAPlatformAdministratorDoesToAnInstitutionIsWrittenDown() throws Exception {
		MockHttpSession platform = platformAdministrator();
		String institution = "/api/v1/platform/institutions/" + this.a.id();
		as(platform, post(institution + "/suspend").content("{\"reason\": \"Unpaid for a year\"}"))
			.andExpect(status().isOk());
		as(platform, post(institution + "/reinstate")).andExpect(status().isOk());
		Number version = JsonPath.read(
				as(platform, get(institution)).andReturn().getResponse().getContentAsString(), "$.version");
		as(platform, put(institution).content("""
				{"code": "%s", "name": "A New Name", "type": "OTHER", "version": %d}
				""".formatted(this.a.code(), version.longValue()))).andExpect(status().isOk());
		as(platform, post(institution + "/deactivate").content("{\"reason\": \"Merged into another\"}"))
			.andExpect(status().isOk());

		String name = this.a.name() + " (" + this.a.code() + ")";
		assertThat(platformLogged(about(this.a.code()), "summary")).containsExactly("Created " + name,
				"Invited " + this.a.administrator().email() + " as an administrator of " + this.a.name(),
				"Activated " + name, "Suspended " + name + ": Unpaid for a year", "Reinstated " + name,
				"Changed the details of A New Name (" + this.a.code() + "), until now " + name,
				"Deactivated A New Name (" + this.a.code() + "): Merged into another");
		assertThat(platformLogged(about(this.a.code()), "action")).containsExactly("INSTITUTION_CREATED",
				"ADMINISTRATOR_INVITED", "INSTITUTION_ACTIVATED", "INSTITUTION_SUSPENDED", "INSTITUTION_REINSTATED",
				"INSTITUTION_CHANGED", "INSTITUTION_DEACTIVATED");
		platformLog("subjectId=" + this.a.id() + "&action=INSTITUTION_SUSPENDED")
			.andExpect(jsonPath("$.content[0].subject.type").value("INSTITUTION"))
			.andExpect(jsonPath("$.content[0].subject.reference").value(this.a.code()))
			.andExpect(jsonPath("$.content[0].actor.email").exists())
			.andExpect(jsonPath("$.content[0].ipAddress").value(nullValue()));
	}

	@Test
	void onlyPlatformAdministratorsReadThePlatformsLog() throws Exception {
		asAdmin(get(LOG)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("auth.forbidden"));
		as(this.staff, get(LOG)).andExpect(status().isForbidden());
		this.mockMvc.perform(get(LOG)).andExpect(status().isUnauthorized());
		as(platformAdministrator(), get(LOG)).andExpect(status().isOk())
			.andExpect(jsonPath("$.page.size").value(50));
	}

	@Test
	void thePlatformsLogAndAnInstitutionsLogHoldDifferentThings() throws Exception {
		// Signing in is nobody's institution: a person may belong to several.
		assertThat(logged("", "action")).doesNotContain("SIGNED_IN", "SIGNED_OUT", "SIGN_IN_FAILED");
		// And nothing done inside an institution reaches the platform's log.
		reported("Excel will not open");
		assertThat(platformLogged("subjectId=" + this.a.id(), "action")).containsExactly("INSTITUTION_CREATED",
				"ADMINISTRATOR_INVITED", "INSTITUTION_ACTIVATED");
	}

	@Test
	void aQuestionThatMakesNoSenseIsRefused() throws Exception {
		MockHttpSession platform = platformAdministrator();
		as(platform, get(LOG + "?from=" + TODAY + "&to=" + TODAY.minusDays(1))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("audit.invalid-period"));
		as(platform, get(LOG + "?sort=summary")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
		as(platform, get(LOG + "?action=EVERYTHING")).andExpect(status().isBadRequest());
	}

}
