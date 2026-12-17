package com.civicdesk.servicedesk;

import java.util.UUID;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.Institution;
import com.civicdesk.TestInstitutions.JoinedMember;
import com.jayway.jsonpath.JsonPath;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import static com.civicdesk.TestCsrf.csrf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Comments, the next-action note and the timeline of a case, end to end. */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class CaseTimelineIT {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private Institution a;

	private JoinedMember staff;

	private JoinedMember officer;

	@BeforeEach
	void anInstitutionWithStaffAndAnItOfficer() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
	}

	private static String cases(Institution institution) {
		return "/api/v1/institutions/" + institution.id() + "/cases";
	}

	private String cases() {
		return cases(this.a);
	}

	private ResultActions as(MockHttpSession session, MockHttpServletRequestBuilder request) throws Exception {
		return this.mockMvc.perform(request.session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	private String report(MockHttpSession session, String type) throws Exception {
		String response = as(session, post(cases()).content("""
				{"type": "%s", "category": "PRINTER", "title": "Printer prints blank pages",
				 "description": "Since Monday.", "equipmentDescription": "HP LaserJet"}
				""".formatted(type))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(response, "$.id");
	}

	private ResultActions move(String caseId, String status, String extra) throws Exception {
		return as(this.officer.session(), post(cases() + "/" + caseId + "/status")
			.content("{\"status\": \"%s\"%s}".formatted(status, (extra != null) ? ", " + extra : "")));
	}

	private ResultActions comment(MockHttpSession session, String caseId, String text) throws Exception {
		return as(session, post(cases() + "/" + caseId + "/comments").content("{\"text\": \"%s\"}".formatted(text)));
	}

	private ResultActions nextAction(MockHttpSession session, String caseId, String nextAction) throws Exception {
		return as(session, put(cases() + "/" + caseId + "/next-action").content(
				"{\"nextAction\": %s}".formatted((nextAction != null) ? "\"" + nextAction + "\"" : "null")));
	}

	private ResultActions timeline(MockHttpSession session, String caseId) throws Exception {
		return as(session, get(cases() + "/" + caseId + "/timeline"));
	}

	private JoinedMember placed(JoinedMember member, String departmentId, String role) throws Exception {
		as(this.a.administrator().session(),
				put("/api/v1/institutions/" + this.a.id() + "/members/" + member.membershipId())
					.content("{\"roles\": [\"%s\"], \"departmentId\": \"%s\"}".formatted(role, departmentId)))
			.andExpect(status().isOk());
		return member;
	}

	// --- the timeline -----------------------------------------------------------------------

	@Test
	void theTimelineTellsTheWholeStoryOfACaseInOrder() throws Exception {
		String caseId = report(this.staff.session(), "SERVICE_REQUEST");

		move(caseId, "IN_PROGRESS", "\"note\": \"Looking at it this afternoon\"").andExpect(status().isOk());
		comment(this.staff.session(), caseId, "It also jams on thick paper.").andExpect(status().isCreated())
			.andExpect(jsonPath("$.type").value("COMMENT"))
			.andExpect(jsonPath("$.actor.membershipId").value(this.staff.membershipId().toString()))
			.andExpect(jsonPath("$.note").value("It also jams on thick paper."))
			.andExpect(jsonPath("$.id").isNotEmpty())
			.andExpect(jsonPath("$.occurredAt").isNotEmpty());
		nextAction(this.officer.session(), caseId, "Order a new toner cartridge").andExpect(status().isOk())
			.andExpect(jsonPath("$.nextAction").value("Order a new toner cartridge"));
		comment(this.officer.session(), caseId, "Cartridge ordered, due Thursday.").andExpect(status().isCreated());
		move(caseId, "RESOLVED", "\"resolution\": \"Toner cartridge replaced.\"").andExpect(status().isOk());

		timeline(this.staff.session(), caseId).andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].type",
					contains("REPORTED", "ASSIGNED", "STATUS_CHANGED", "COMMENT", "NEXT_ACTION_CHANGED", "COMMENT",
							"STATUS_CHANGED")))
			.andExpect(jsonPath("$.page.totalElements").value(7))
			// Reported by the member of staff.
			.andExpect(jsonPath("$.content[0].actor.membershipId").value(this.staff.membershipId().toString()))
			.andExpect(jsonPath("$.content[0].actor.displayName").value("Invited Person"))
			.andExpect(jsonPath("$.content[0].toStatus").value("REPORTED"))
			// Picked up by the officer, who became responsible for it.
			.andExpect(jsonPath("$.content[1].fromAssignee").doesNotExist())
			.andExpect(jsonPath("$.content[1].toAssignee.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.content[2].actor.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.content[2].fromStatus").value("REPORTED"))
			.andExpect(jsonPath("$.content[2].toStatus").value("IN_PROGRESS"))
			.andExpect(jsonPath("$.content[2].note").value("Looking at it this afternoon"))
			.andExpect(jsonPath("$.content[3].note").value("It also jams on thick paper."))
			.andExpect(jsonPath("$.content[4].note").value("Order a new toner cartridge"))
			.andExpect(jsonPath("$.content[5].actor.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.content[6].toStatus").value("RESOLVED"))
			.andExpect(jsonPath("$.content[6].note").value("Toner cartridge replaced."));
	}

	@Test
	void theTimelineComesInPagesAndCanBeReadNewestFirst() throws Exception {
		String caseId = report(this.staff.session(), "SERVICE_REQUEST");
		for (String text : new String[] { "first", "second", "third" }) {
			comment(this.staff.session(), caseId, text).andExpect(status().isCreated());
		}
		String timeline = cases() + "/" + caseId + "/timeline";

		as(this.staff.session(), get(timeline).param("size", "2")).andExpect(jsonPath("$.content", hasSize(2)))
			.andExpect(jsonPath("$.content[1].note").value("first"))
			.andExpect(jsonPath("$.page.totalElements").value(4))
			.andExpect(jsonPath("$.page.totalPages").value(2));
		as(this.staff.session(), get(timeline).param("size", "2").param("page", "1"))
			.andExpect(jsonPath("$.content[*].note", contains("second", "third")));
		as(this.staff.session(), get(timeline).param("sort", "occurredAt,desc"))
			.andExpect(jsonPath("$.content[*].type", contains("COMMENT", "COMMENT", "COMMENT", "REPORTED")))
			.andExpect(jsonPath("$.content[0].note").value("third"));
		as(this.staff.session(), get(timeline).param("sort", "note")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
	}

	// --- who may read and comment -----------------------------------------------------------

	@Test
	void whoeverCanSeeACaseCanReadItsTimelineAndCommentAndNobodyElseCan() throws Exception {
		String finance = JsonPath.read(as(this.a.administrator().session(),
				post("/api/v1/institutions/" + this.a.id() + "/departments")
					.content("{\"code\": \"FIN\", \"name\": \"Finance\"}"))
			.andReturn()
			.getResponse()
			.getContentAsString(), "$.id");
		JoinedMember financeStaff = placed(TestInstitutions.join(this.mockMvc, this.a, "STAFF"), finance, "STAFF");
		JoinedMember financeManager = placed(TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER"), finance,
				"DEPARTMENT_MANAGER");
		JoinedMember otherManager = TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER");
		String caseId = report(financeStaff.session(), "SERVICE_REQUEST");

		// The reporter, their department's manager, IT staff and the administrator.
		comment(financeStaff.session(), caseId, "from the reporter").andExpect(status().isCreated());
		comment(financeManager.session(), caseId, "from the manager").andExpect(status().isCreated());
		comment(this.officer.session(), caseId, "from IT").andExpect(status().isCreated());
		comment(this.a.administrator().session(), caseId, "from the administrator").andExpect(status().isCreated());

		// A colleague and the manager of another department cannot see the case at all.
		for (MockHttpSession outsider : new MockHttpSession[] { this.staff.session(), otherManager.session() }) {
			timeline(outsider, caseId).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("case.not-found"));
			comment(outsider, caseId, "let me in").andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("case.not-found"));
		}
		this.mockMvc.perform(get(cases() + "/" + caseId + "/timeline")).andExpect(status().isUnauthorized());

		// Everyone who can see it reads the same timeline.
		for (MockHttpSession reader : new MockHttpSession[] { financeStaff.session(), financeManager.session(),
				this.officer.session(), this.a.administrator().session() }) {
			timeline(reader, caseId).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[?(@.type == 'COMMENT')].note",
						contains("from the reporter", "from the manager", "from IT", "from the administrator")));
		}
	}

	@Test
	void anotherInstitutionCanNeitherReadNorAddToACasesTimeline() throws Exception {
		Institution b = TestInstitutions.createActive(this.mockMvc);
		MockHttpSession adminOfB = b.administrator().session();
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, b, "IT_OFFICER");
		String caseId = report(this.staff.session(), "SERVICE_REQUEST");
		comment(this.staff.session(), caseId, "A's own business").andExpect(status().isCreated());

		// Through their own institution's address: the case is not in their institution.
		as(adminOfB, get(cases(b) + "/" + caseId + "/timeline")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		as(adminOfB, post(cases(b) + "/" + caseId + "/comments").content("{\"text\": \"planted\"}"))
			.andExpect(status().isNotFound());
		as(adminOfB, put(cases(b) + "/" + caseId + "/next-action").content("{\"nextAction\": \"planted\"}"))
			.andExpect(status().isNotFound());
		// Through A's address: they are not a member of A.
		as(adminOfB, get(cases() + "/" + caseId + "/timeline")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(adminOfB, post(cases() + "/" + caseId + "/comments").content("{\"text\": \"planted\"}"))
			.andExpect(status().isNotFound());

		timeline(this.staff.session(), caseId).andExpect(jsonPath("$.content[*].type", contains("REPORTED", "COMMENT")));
		// The database refuses a comment on another institution's case too, even for plain SQL.
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, b.id(),
					() -> this.jdbcTemplate.update("""
							INSERT INTO service_case_activity (institution_id, case_id, activity_type, actor, note)
							VALUES (?, ?, 'COMMENT', ?, 'planted')
							""", b.id(), UUID.fromString(caseId), officerOfB.membershipId())))
			.rootCause()
			.hasMessageContaining("fk_case_activity_case");
	}

	// --- comments ---------------------------------------------------------------------------

	@Test
	void aCommentMustSaySomethingAndCanStillBeAddedOnceTheCaseIsFinished() throws Exception {
		String caseId = report(this.staff.session(), "SERVICE_REQUEST");

		comment(this.staff.session(), caseId, "   ").andExpect(status().isBadRequest());
		as(this.staff.session(), post(cases() + "/" + caseId + "/comments").content("{}"))
			.andExpect(status().isBadRequest());
		comment(this.staff.session(), caseId, "x".repeat(4001)).andExpect(status().isBadRequest());
		comment(this.staff.session(), caseId, "  with spaces around  ").andExpect(status().isCreated())
			.andExpect(jsonPath("$.note").value("with spaces around"));

		move(caseId, "CANCELLED", "\"note\": \"Duplicate of another case\"").andExpect(status().isOk());
		comment(this.staff.session(), caseId, "Thank you, understood.").andExpect(status().isCreated());

		// A comment leaves the case itself exactly as it was.
		as(this.staff.session(), get(cases() + "/" + caseId)).andExpect(jsonPath("$.status").value("CANCELLED"))
			.andExpect(jsonPath("$.version").value(1));
		timeline(this.staff.session(), caseId).andExpect(jsonPath("$.content[*].type",
				contains("REPORTED", "COMMENT", "STATUS_CHANGED", "COMMENT")));
		// The database will not store an empty comment either.
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update("""
							INSERT INTO service_case_activity (institution_id, case_id, activity_type, actor, note)
							VALUES (?, ?, 'COMMENT', ?, '  ')
							""", this.a.id(), UUID.fromString(caseId), this.staff.membershipId())))
			.rootCause()
			.hasMessageContaining("ck_case_activity_comment");
	}

	// --- the next action --------------------------------------------------------------------

	@Test
	void itStaffSayWhatHappensNextAndEveryChangeIsOnTheTimeline() throws Exception {
		String caseId = report(this.staff.session(), "SERVICE_REQUEST");

		// The person who reported the case reads the note but does not set it.
		nextAction(this.staff.session(), caseId, "Fix it today").andExpect(status().isForbidden());
		nextAction(this.officer.session(), caseId, "x".repeat(301)).andExpect(status().isBadRequest());

		nextAction(this.officer.session(), caseId, "  Waiting for the supplier's quotation  ").andExpect(status().isOk())
			.andExpect(jsonPath("$.nextAction").value("Waiting for the supplier's quotation"))
			// Noting what comes next is not the same as starting work on the case.
			.andExpect(jsonPath("$.status").value("REPORTED"))
			.andExpect(jsonPath("$.assignedTo").doesNotExist());
		// Saying the same thing again changes nothing and records nothing.
		nextAction(this.officer.session(), caseId, "Waiting for the supplier's quotation").andExpect(status().isOk());
		as(this.staff.session(), get(cases() + "/" + caseId))
			.andExpect(jsonPath("$.nextAction").value("Waiting for the supplier's quotation"));
		nextAction(this.officer.session(), caseId, null).andExpect(status().isOk())
			.andExpect(jsonPath("$.nextAction").doesNotExist());

		timeline(this.staff.session(), caseId)
			.andExpect(jsonPath("$.content[*].type", contains("REPORTED", "NEXT_ACTION_CHANGED", "NEXT_ACTION_CHANGED")))
			.andExpect(jsonPath("$.content[1].note").value("Waiting for the supplier's quotation"))
			.andExpect(jsonPath("$.content[1].actor.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.content[2].note").doesNotExist());
	}

	@Test
	void aFinishedCaseHasNothingLeftToDo() throws Exception {
		String caseId = report(this.staff.session(), "EQUIPMENT_REPAIR");
		move(caseId, "UNDER_INSPECTION", null).andExpect(status().isOk());
		nextAction(this.officer.session(), caseId, "Test with a spare drum unit").andExpect(status().isOk());

		move(caseId, "CLOSED", "\"resolution\": \"Drum unit replaced.\"").andExpect(status().isOk())
			.andExpect(jsonPath("$.nextAction").doesNotExist());
		nextAction(this.officer.session(), caseId, "One more thing").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.finished"));

		// The database holds the same line, even for SQL that skips the application.
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update("UPDATE service_case SET next_action = 'One more thing' WHERE id = ?",
							UUID.fromString(caseId))))
			.rootCause()
			.hasMessageContaining("ck_service_case_next_action_finished");
	}

}
