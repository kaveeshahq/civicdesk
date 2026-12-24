package com.civicdesk.audit;

import java.nio.charset.StandardCharsets;
import java.util.List;

import com.civicdesk.TestData;
import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who may read the institution's audit log, how it is searched, and that nobody can rewrite it. */
class AuditLogApiIT extends AuditScenario {

	private static final List<String> BOTH = List.of("/audit-log", "/audit-log.csv");

	private String aCaseThatWasWorkedOn() throws Exception {
		String caseId = reported("Excel will not open");
		move(this.officer.session(), caseId, "IN_PROGRESS", null);
		return caseId;
	}

	// --- who may read it ---------------------------------------------------------------------

	@Test
	void theAdministratorReadsTheLogAndNobodyElseInTheInstitution() throws Exception {
		for (String path : BOTH) {
			asAdmin(get(in(path))).andExpect(status().isOk());
			as(this.officer, get(in(path))).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("auth.forbidden"));
			as(this.staff, get(in(path))).andExpect(status().isForbidden());
		}
		asAdmin(get(in("/membership"))).andExpect(jsonPath("$.permissions", hasItem("institution.audit.view")));
		as(this.officer, get(in("/membership")))
			.andExpect(jsonPath("$.permissions", not(hasItem("institution.audit.view"))));
	}

	@Test
	void nobodyFromOutsideTheInstitutionReadsItsLog() throws Exception {
		MockHttpSession otherAdministrator = this.b.administrator().session();
		MockHttpSession platform = platformAdministrator();
		for (String path : BOTH) {
			as(otherAdministrator, get(in(path))).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("institution.not-found"));
			as(platform, get(in(path))).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("institution.platform-administrator-not-allowed"));
			this.mockMvc.perform(get(in(path))).andExpect(status().isUnauthorized());
		}
	}

	@Test
	void anInstitutionsLogHoldsItsOwnLinesOnly() throws Exception {
		String caseId = aCaseThatWasWorkedOn();
		MockHttpSession otherAdministrator = this.b.administrator().session();

		// The other institution has done nothing but take in its administrator.
		as(otherAdministrator, get(base(this.b) + "/audit-log")).andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].subject.reference", everyItem(is(this.b.administrator().email()))))
			.andExpect(jsonPath("$.content[*].area", everyItem(is("MEMBER"))));
		// Asking it for a record of the first institution by id finds nothing either.
		as(otherAdministrator, get(base(this.b) + "/audit-log?subjectId=" + caseId))
			.andExpect(jsonPath("$.page.totalElements").value(0));
		as(otherAdministrator, get(base(this.b) + "/audit-log?actor=" + this.officer.membershipId()))
			.andExpect(jsonPath("$.page.totalElements").value(0));
	}

	// --- searching it ------------------------------------------------------------------------

	@Test
	void theLogIsNarrowedToAPersonAKindOfRecordAnActionOrOneRecord() throws Exception {
		String caseId = aCaseThatWasWorkedOn();
		String otherCase = reported("No network in room 4");

		assertThat(logged("actor=" + this.staff.membershipId(), "action")).containsExactly("JOINED", "REPORTED",
				"REPORTED");
		// Whoever starts on a case that nobody has, takes it: that is a line of its own.
		assertThat(logged("area=CASE", "action")).containsExactly("REPORTED", "ASSIGNED", "STATUS_CHANGED", "REPORTED");
		assertThat(logged("action=STATUS_CHANGED", "subject.id")).containsExactly(caseId);
		assertThat(logged("subjectId=" + otherCase, "action")).containsExactly("REPORTED");
		assertThat(logged("area=CASE&actor=" + this.officer.membershipId(), "action")).containsExactly("ASSIGNED",
				"STATUS_CHANGED");
		assertThat(logged("area=LETTER", "action")).isEmpty();
	}

	@Test
	void theLogIsNarrowedToDaysInSriLankaTime() throws Exception {
		aCaseThatWasWorkedOn();
		long everything = linesInLog();

		assertThat(logged("from=" + TODAY + "&to=" + TODAY, "action")).hasSize((int) everything);
		assertThat(logged("from=" + TODAY, "action")).hasSize((int) everything);
		assertThat(logged("to=" + TODAY, "action")).hasSize((int) everything);
		assertThat(logged("to=" + TODAY.minusDays(1), "action")).isEmpty();
		assertThat(logged("from=" + TODAY.plusDays(1), "action")).isEmpty();
	}

	@Test
	void theNewestLineComesFirstAndTheLogComesInPages() throws Exception {
		String caseId = aCaseThatWasWorkedOn();
		long everything = linesInLog();

		asAdmin(get(in("/audit-log"))).andExpect(jsonPath("$.content[0].action").value("STATUS_CHANGED"))
			.andExpect(jsonPath("$.content[0].subject.id").value(caseId))
			.andExpect(jsonPath("$.content[1].action").value("ASSIGNED"))
			.andExpect(jsonPath("$.content[2].action").value("REPORTED"))
			.andExpect(jsonPath("$.page.size").value(50));
		asAdmin(get(in("/audit-log?size=2&page=1"))).andExpect(jsonPath("$.content.length()").value(2))
			.andExpect(jsonPath("$.page.totalElements").value(everything))
			.andExpect(jsonPath("$.page.number").value(1));
		asAdmin(get(in("/audit-log?sort=occurredAt,asc&size=1")))
			.andExpect(jsonPath("$.content[0].action").value("INVITED"));
	}

	@Test
	void aQuestionThatMakesNoSenseIsRefused() throws Exception {
		asAdmin(get(in("/audit-log?from=" + TODAY + "&to=" + TODAY.minusDays(1)))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("audit.invalid-period"));
		asAdmin(get(in("/audit-log.csv?from=" + TODAY + "&to=" + TODAY.minusDays(1))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("audit.invalid-period"));
		asAdmin(get(in("/audit-log?sort=summary"))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
		asAdmin(get(in("/audit-log?area=EVERYTHING"))).andExpect(status().isBadRequest());
		asAdmin(get(in("/audit-log?actor=somebody"))).andExpect(status().isBadRequest());
		asAdmin(get(in("/audit-log?from=yesterday"))).andExpect(status().isBadRequest());
	}

	// --- taking it out as a file -------------------------------------------------------------

	@Test
	void theLogIsDownloadedAsATableNewestFirst() throws Exception {
		aCaseThatWasWorkedOn();
		long everything = linesInLog();

		MvcResult result = asAdmin(get(in("/audit-log.csv"))).andExpect(status().isOk())
			.andExpect(content().contentType("text/csv;charset=UTF-8"))
			.andExpect(header().string("Content-Disposition",
					"attachment; filename=\"civicdesk-audit-log-" + TODAY + ".csv\""))
			.andExpect(header().string("Cache-Control", "no-store"))
			.andReturn();
		String[] rows = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8).split("\r\n");

		assertThat(rows[0]).isEqualTo("\uFEFFWhen,Who,Area,Action,Record,What happened");
		assertThat(rows).hasSize((int) everything + 1);
		assertThat(rows[1]).contains(",Nimal Silva,Cases,Status changed,IT-")
			.endsWith(",Status changed: Reported to In progress");
		// The administrator was invited by the platform, which is nobody in this institution.
		assertThat(rows[rows.length - 1]).contains(",Platform administration,Members,Invited,");
	}

	@Test
	void aNarrowedDownloadIsNamedAfterItsDaysAndHoldsOnlyWhatWasAskedFor() throws Exception {
		aCaseThatWasWorkedOn();

		MvcResult result = asAdmin(get(in("/audit-log.csv?area=CASE&from=" + TODAY.minusDays(7) + "&to=" + TODAY)))
			.andExpect(header().string("Content-Disposition",
					"attachment; filename=\"civicdesk-audit-log-" + TODAY.minusDays(7) + "-to-" + TODAY + ".csv\""))
			.andReturn();

		assertThat(new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8).split("\r\n"))
			.hasSize(4);
	}

	@Test
	void takingTheLogOutIsItselfWrittenToTheLog() throws Exception {
		aCaseThatWasWorkedOn();
		long everything = linesInLog();

		asAdmin(get(in("/audit-log.csv"))).andExpect(status().isOk());
		asAdmin(get(in("/audit-log.csv?area=CASE&actor=" + this.staff.membershipId() + "&from=" + TODAY)))
			.andExpect(status().isOk());

		assertThat(logged("area=AUDIT", "summary")).containsExactly(
				"Log downloaded: " + everything + " lines, all days",
				"Log downloaded: 1 line, from " + TODAY + ", by Sunil Fernando, cases");
		log("area=AUDIT").andExpect(jsonPath("$.content[0].actor.membershipId").value(this.admin.toString()))
			.andExpect(jsonPath("$.content[0].action").value("LOG_DOWNLOADED"))
			.andExpect(jsonPath("$.content[0].subject").doesNotExist());
		// Reading it on screen is not written down: the log would fill with its own readers.
		long afterDownloads = linesInLog();
		asAdmin(get(in("/audit-log"))).andExpect(status().isOk());
		assertThat(linesInLog()).isEqualTo(afterDownloads);
	}

	// --- nobody rewrites it ------------------------------------------------------------------

	@Test
	void theApplicationMayAddToTheLogsAndReadThemAndNothingElse() {
		for (String table : List.of("audit_event", "platform_audit_event")) {
			assertThat(may(table, "INSERT")).as("add to %s", table).isTrue();
			assertThat(may(table, "SELECT")).as("read %s", table).isTrue();
			assertThat(may(table, "UPDATE")).as("change %s", table).isFalse();
			assertThat(may(table, "DELETE")).as("remove from %s", table).isFalse();
			assertThat(may(table, "TRUNCATE")).as("empty %s", table).isFalse();
		}
	}

	@Test
	void theDatabaseRefusesAChangeToALineWhoeverTheApplicationThinksItIs() throws Exception {
		aCaseThatWasWorkedOn();

		assertThat(refused("UPDATE audit_event SET summary = 'Nothing happened'")).contains("permission denied");
		assertThat(refused("DELETE FROM audit_event")).contains("permission denied");
		assertThat(refused("DELETE FROM platform_audit_event")).contains("permission denied");
		assertThat(logged("area=CASE", "action")).containsExactly("REPORTED", "ASSIGNED", "STATUS_CHANGED");
	}

	private boolean may(String table, String privilege) {
		return Boolean.TRUE.equals(this.jdbcTemplate.queryForObject("SELECT has_table_privilege(current_user, ?, ?)",
				Boolean.class, table, privilege));
	}

	/** Tries a statement as the application, inside the first institution, and answers why it failed. */
	private String refused(String sql) {
		try {
			TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> this.jdbcTemplate.update(sql));
			return "it was allowed";
		}
		catch (RuntimeException ex) {
			Throwable cause = ex;
			while (cause.getCause() != null) {
				cause = cause.getCause();
			}
			return String.valueOf(cause.getMessage());
		}
	}

}
