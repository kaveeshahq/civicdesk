package com.civicdesk.problem;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.Institution;
import com.civicdesk.TestInstitutions.JoinedMember;
import com.civicdesk.TestSessions;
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
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Working on problems, end to end: the application and its real database. Covers the stages a
 * problem goes through and what each asks for, who is responsible, the incidents and cases a
 * problem is behind, its corrective actions, and the list of where trouble repeats.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class ProblemWorkflowIT {

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Colombo"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private Institution a;

	private Institution b;

	private JoinedMember officer;

	private JoinedMember staff;

	private String polonnaruwa;

	@BeforeEach
	void twoInstitutionsAnItOfficerAndAMemberOfStaff() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		this.staff = join(this.a, "Sunil Fernando", "STAFF");
		this.polonnaruwa = location(this.a, "POL", "Polonnaruwa Rehabilitation Centre");
	}

	private static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	private String problems() {
		return base(this.a) + "/problems";
	}

	private ResultActions as(MockHttpSession session, MockHttpServletRequestBuilder request) throws Exception {
		return this.mockMvc.perform(request.session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	private ResultActions asOfficer(MockHttpServletRequestBuilder request) throws Exception {
		return as(this.officer.session(), request);
	}

	private ResultActions asAdminOf(Institution institution, MockHttpServletRequestBuilder request) throws Exception {
		return as(institution.administrator().session(), request);
	}

	private static String id(ResultActions created) throws Exception {
		return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
				"$.id");
	}

	private static <T> T read(ResultActions response, String path) throws Exception {
		return JsonPath.read(response.andReturn().getResponse().getContentAsString(), path);
	}

	private static String idOf(String url) {
		return url.substring(url.lastIndexOf('/') + 1);
	}

	private String location(Institution institution, String code, String name) throws Exception {
		return id(asAdminOf(institution, post(base(institution) + "/locations")
			.content("{\"code\": \"%s\", \"name\": \"%s\", \"type\": \"CENTRE\"}".formatted(code, name))));
	}

	/** Someone who joins the institution under their own name. */
	private JoinedMember join(Institution institution, String name, String role) throws Exception {
		String email = TestInstitutions.uniqueEmail();
		String invited = asAdminOf(institution, post(base(institution) + "/members/invitations").content("""
				{"email": "%s", "displayName": "%s", "roles": ["%s"], "departmentId": null, "locationId": null}
				""".formatted(email, name, role)))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		TestInstitutions.accept(this.mockMvc, JsonPath.read(invited, "$.token"), TestInstitutions.MEMBER_PASSWORD)
			.andExpect(status().isOk());
		return new JoinedMember(UUID.fromString(JsonPath.read(invited, "$.membershipId")), email,
				TestSessions.signIn(this.mockMvc, email, TestInstitutions.MEMBER_PASSWORD));
	}

	private String asset(String description) throws Exception {
		return id(asOfficer(post(base(this.a) + "/assets").content("""
				{"category": "PRINTER", "description": "%s", "locationId": "%s"}
				""".formatted(description, this.polonnaruwa))));
	}

	private String incident(String title, String category, String locationId) throws Exception {
		return id(asOfficer(post(base(this.a) + "/incidents").content("""
				{"title": "%s", "description": "It does not work.", "category": "%s", "severity": "HIGH",
				 "locationIds": [%s]}
				""".formatted(title, category, (locationId != null) ? "\"" + locationId + "\"" : ""))));
	}

	private String reportedCase(String title, String assetId) throws Exception {
		return id(asOfficer(post(base(this.a) + "/cases").content("""
				{"type": "EQUIPMENT_REPAIR", "category": "PRINTER", "title": "%s", "description": "Please help."%s}
				""".formatted(title, (assetId != null) ? ", \"assetId\": \"" + assetId + "\"" : ""))));
	}

	/** Writes down a problem and returns its URL. */
	private String problem(String title) throws Exception {
		return problems() + "/" + id(asOfficer(post(problems()).content("""
				{"title": "%s", "description": "It has gone down three times since October.", "category": "NETWORK"}
				""".formatted(title))));
	}

	private ResultActions move(String url, String body) throws Exception {
		return asOfficer(post(url + "/status").content(body));
	}

	private static String action(String description, UUID assignedTo, LocalDate dueOn) {
		return "{\"description\": \"%s\", \"assignedTo\": \"%s\", \"dueOn\": \"%s\"}".formatted(description, assignedTo,
				dueOn);
	}

	private String asked(String url, String description, LocalDate dueOn) throws Exception {
		return id(asOfficer(post(url + "/actions").content(action(description, this.officer.membershipId(), dueOn))));
	}

	// --- stages ------------------------------------------------------------------------------

	@Test
	void aProblemGoesFromSomethingKeepsGoingWrongToWhyToWhatWasDone() throws Exception {
		String url = problem("Core switch keeps failing");

		move(url, "{\"status\": \"INVESTIGATING\", \"note\": \"Asking the supplier for the logs.\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("INVESTIGATING"))
			.andExpect(jsonPath("$.rootCause").doesNotExist())
			.andExpect(jsonPath("$.nextStatuses", contains("IDENTIFIED")));

		// Identifying the cause says what it is.
		move(url, "{\"status\": \"IDENTIFIED\", \"note\": \"Found it\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("problem.root-cause-required"));
		move(url, "{\"status\": \"IDENTIFIED\", \"rootCause\": \"  The power supply overheats.  \"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("IDENTIFIED"))
			.andExpect(jsonPath("$.rootCause").value("The power supply overheats."))
			.andExpect(jsonPath("$.resolution").doesNotExist())
			.andExpect(jsonPath("$.nextStatuses", contains("INVESTIGATING", "RESOLVED")));

		// Resolving says what was done about it.
		move(url, "{\"status\": \"RESOLVED\", \"note\": \"Done\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("problem.resolution-required"));
		move(url, "{\"status\": \"RESOLVED\", \"resolution\": \" A new power supply and a fan were fitted. \"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RESOLVED"))
			.andExpect(jsonPath("$.resolution").value("A new power supply and a fan were fitted."))
			.andExpect(jsonPath("$.rootCause").value("The power supply overheats."))
			.andExpect(jsonPath("$.nextStatuses", contains("IDENTIFIED", "CLOSED")));

		move(url, "{\"status\": \"CLOSED\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CLOSED"))
			.andExpect(jsonPath("$.nextStatuses", hasSize(0)));

		asOfficer(get(url + "/timeline")).andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].type",
					contains("RECORDED", "STATUS_CHANGED", "STATUS_CHANGED", "STATUS_CHANGED", "STATUS_CHANGED")))
			.andExpect(jsonPath("$.content[*].toStatus",
					contains("OPEN", "INVESTIGATING", "IDENTIFIED", "RESOLVED", "CLOSED")))
			.andExpect(jsonPath("$.content[1].fromStatus").value("OPEN"))
			.andExpect(jsonPath("$.content[1].note").value("Asking the supplier for the logs."))
			.andExpect(jsonPath("$.content[2].note").value("The power supply overheats."))
			.andExpect(jsonPath("$.content[3].note").value("A new power supply and a fan were fitted."))
			.andExpect(jsonPath("$.content[4].note").doesNotExist());

		// A closed problem is finished: nothing about it changes any more.
		String outage = incident("Network down", "NETWORK", this.polonnaruwa);
		for (ResultActions refused : new ResultActions[] {
				move(url, "{\"status\": \"IDENTIFIED\", \"note\": \"Again\"}"),
				asOfficer(post(url + "/updates").content("{\"text\": \"One more thing\"}")),
				asOfficer(post(url + "/withdraw").content("{\"reason\": \"A mistake after all\"}")),
				asOfficer(put(url + "/assignee")
					.content("{\"membershipId\": \"%s\"}".formatted(this.officer.membershipId()))),
				asOfficer(put(url + "/incidents/" + outage)), asOfficer(delete(url + "/incidents/" + outage)),
				asOfficer(post(url + "/actions").content(action("Too late", this.officer.membershipId(), TODAY))),
				asOfficer(put(url).content("""
						{"title": "Rewritten", "description": "x", "category": "NETWORK", "rootCause": "x",
						 "knownIssue": false, "version": %d}
						""".formatted((Integer) read(asOfficer(get(url)), "$.version")))) }) {
			refused.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("problem.closed"));
		}
		asOfficer(get(problems()).param("open", "true")).andExpect(jsonPath("$.content", hasSize(0)));
	}

	@Test
	void aProblemOnlyMovesWhereItsStageAllowsAndGoingBackNeedsAReason() throws Exception {
		String url = problem("Core switch keeps failing");

		for (String notFromOpen : new String[] { "OPEN", "RESOLVED", "CLOSED", "WITHDRAWN" }) {
			move(url, "{\"status\": \"%s\", \"note\": \"x\", \"rootCause\": \"x\", \"resolution\": \"x\"}"
				.formatted(notFromOpen))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("problem.invalid-status-transition"));
		}
		move(url, "{\"note\": \"Where to?\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		move(url, "{\"status\": \"HOPELESS\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));
		move(problems() + "/" + UUID.randomUUID(), "{\"status\": \"INVESTIGATING\"}").andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("problem.not-found"));

		// The cause can be known at once, without a stage of looking for it.
		move(url, "{\"status\": \"IDENTIFIED\", \"rootCause\": \"The power supply overheats.\"}")
			.andExpect(status().isOk());
		// It was not the cause after all: the problem stops claiming it.
		move(url, "{\"status\": \"INVESTIGATING\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("problem.note-required"));
		move(url, "{\"status\": \"INVESTIGATING\", \"note\": \"It failed again with a new power supply.\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("INVESTIGATING"))
			.andExpect(jsonPath("$.rootCause").doesNotExist());
		move(url, "{\"status\": \"IDENTIFIED\", \"rootCause\": \"The room has no ventilation.\"}")
			.andExpect(status().isOk());
		move(url, "{\"status\": \"RESOLVED\", \"resolution\": \"The switch was moved.\"}").andExpect(status().isOk());

		// The trouble came back: the resolution is taken back, the cause stays unless a new one is
		// given.
		move(url, "{\"status\": \"IDENTIFIED\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("problem.note-required"));
		move(url, "{\"status\": \"IDENTIFIED\", \"note\": \"It overheated again in March.\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("IDENTIFIED"))
			.andExpect(jsonPath("$.resolution").doesNotExist())
			.andExpect(jsonPath("$.rootCause").value("The room has no ventilation."));
		asOfficer(get(url + "/timeline?sort=occurredAt,desc&size=1"))
			.andExpect(jsonPath("$.content[0].fromStatus").value("RESOLVED"))
			.andExpect(jsonPath("$.content[0].toStatus").value("IDENTIFIED"))
			.andExpect(jsonPath("$.content[0].note").value("It overheated again in March."));
	}

	// --- who is responsible, updates, mistakes -----------------------------------------------

	@Test
	void someoneIsAlwaysResponsibleAndOnlyActiveItStaffCanBe() throws Exception {
		JoinedMember kumari = join(this.a, "Kumari Perera", "IT_OFFICER");
		JoinedMember gone = join(this.a, "Nimal Silva", "IT_OFFICER");
		asAdminOf(this.a, post(base(this.a) + "/members/" + gone.membershipId() + "/suspend"))
			.andExpect(status().isOk());
		String url = problem("Core switch keeps failing");

		asOfficer(put(url + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(kumari.membershipId())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.assignedTo.displayName").value("Kumari Perera"))
			.andExpect(jsonPath("$.recordedBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.version").value(1));
		// Naming whoever already is responsible changes nothing.
		asOfficer(put(url + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(kumari.membershipId())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(1));
		asOfficer(get(url + "/timeline")).andExpect(jsonPath("$.content[*].type", contains("RECORDED", "ASSIGNED")))
			.andExpect(jsonPath("$.content[1].note").value("Invited Person → Kumari Perera"));

		asOfficer(put(url + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(this.staff.membershipId())))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("problem.assignee-not-eligible"));
		asOfficer(put(url + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(gone.membershipId())))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("problem.assignee-not-eligible"));
		asOfficer(put(url + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(UUID.randomUUID())))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("membership.not-found"));
		asOfficer(put(url + "/assignee").content("{}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(get(url)).andExpect(jsonPath("$.assignedTo.displayName").value("Kumari Perera"));
	}

	@Test
	void updatesBuildAHistoryAndAMistakeIsWithdrawnWithItsOpenActionsDropped() throws Exception {
		String url = problem("Entered twice");

		asOfficer(post(url + "/updates").content("{\"text\": \"  The supplier has been asked for the logs.  \"}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.type").value("UPDATE"))
			.andExpect(jsonPath("$.note").value("The supplier has been asked for the logs."))
			.andExpect(jsonPath("$.actor.membershipId").value(this.officer.membershipId().toString()));
		asOfficer(post(url + "/updates").content("{\"text\": \"  \"}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(get(url + "/timeline").param("sort", "note")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
		// An update does not change the problem.
		asOfficer(get(url)).andExpect(jsonPath("$.version").value(0));

		String done = asked(url, "Ask the supplier", TODAY.plusDays(3));
		asOfficer(post(url + "/actions/" + done + "/complete").content("{}")).andExpect(status().isOk());
		String open = asked(url, "Fit a fan", TODAY.plusDays(7));
		asOfficer(post(url + "/withdraw").content("{\"reason\": \" \"}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(post(url + "/withdraw").content("{\"reason\": \" Entered twice, see the other one. \"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("WITHDRAWN"))
			.andExpect(jsonPath("$.withdrawnReason").value("Entered twice, see the other one."))
			.andExpect(jsonPath("$.openActionCount").value(0))
			.andExpect(jsonPath("$.nextStatuses", hasSize(0)));

		// What was still to be done is dropped; what was done stays done.
		asOfficer(get(url + "/actions")).andExpect(jsonPath("$[*].status", contains("DONE", "DROPPED")))
			.andExpect(jsonPath("$[1].id").value(open))
			.andExpect(jsonPath("$[1].closedNote").value("The problem was withdrawn."));
		asOfficer(get(url + "/timeline?sort=occurredAt,desc&size=2"))
			.andExpect(jsonPath("$.content[*].type", contains("WITHDRAWN", "ACTION_DROPPED")))
			.andExpect(jsonPath("$.content[0].note").value("Entered twice, see the other one."));
		asOfficer(get(problems() + "/open-actions")).andExpect(jsonPath("$", hasSize(0)));
		// Withdrawn is final, and it stays on record.
		for (ResultActions refused : new ResultActions[] {
				asOfficer(post(url + "/withdraw").content("{\"reason\": \"Again\"}")),
				move(url, "{\"status\": \"INVESTIGATING\"}"),
				asOfficer(post(url + "/updates").content("{\"text\": \"Still here\"}")),
				asOfficer(post(url + "/actions").content(action("More", this.officer.membershipId(), TODAY))) }) {
			refused.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("problem.withdrawn"));
		}
		asOfficer(get(problems()).param("status", "WITHDRAWN")).andExpect(jsonPath("$.content", hasSize(1)));
	}

	// --- the incidents and cases a problem is behind -----------------------------------------

	@Test
	void incidentsAndCasesAreLinkedToTheProblemBehindThem() throws Exception {
		String url = problem("Core switch keeps failing");
		String other = problem("The room has no ventilation");
		String outage = incident("Network down at Polonnaruwa", "NETWORK", this.polonnaruwa);
		String again = incident("Network down again", "NETWORK", this.polonnaruwa);
		String caseId = reportedCase("Cannot print", null);

		asOfficer(put(url + "/incidents/" + outage)).andExpect(status().isOk())
			.andExpect(jsonPath("$.incidentCount").value(1));
		asOfficer(put(url + "/incidents/" + again)).andExpect(status().isOk())
			.andExpect(jsonPath("$.incidentCount").value(2));
		// Saying it again changes nothing.
		asOfficer(put(url + "/incidents/" + outage)).andExpect(status().isOk())
			.andExpect(jsonPath("$.incidentCount").value(2))
			.andExpect(jsonPath("$.version").value(0));
		asOfficer(put(url + "/cases/" + caseId)).andExpect(status().isOk()).andExpect(jsonPath("$.caseCount").value(1));
		asOfficer(put(url + "/cases/" + caseId)).andExpect(status().isOk()).andExpect(jsonPath("$.caseCount").value(1));
		// One outage can have more than one cause behind it.
		asOfficer(put(other + "/incidents/" + outage)).andExpect(status().isOk())
			.andExpect(jsonPath("$.incidentCount").value(1));
		asOfficer(put(other + "/cases/" + caseId)).andExpect(status().isOk());

		asOfficer(get(url + "/incidents")).andExpect(status().isOk())
			.andExpect(jsonPath("$[*].id", contains(outage, again)))
			.andExpect(jsonPath("$[0].incidentNumber", matchesPattern("INC-\\d{4}-0001")))
			.andExpect(jsonPath("$[0].title").value("Network down at Polonnaruwa"))
			.andExpect(jsonPath("$[0].status").value("OPEN"))
			.andExpect(jsonPath("$[0].startedAt").exists())
			.andExpect(jsonPath("$[0].linkedAt").exists());
		asOfficer(get(url + "/cases")).andExpect(jsonPath("$[*].id", contains(caseId)))
			.andExpect(jsonPath("$[0].caseNumber", matchesPattern("IT-\\d{4}-0001")))
			.andExpect(jsonPath("$[0].title").value("Cannot print"))
			.andExpect(jsonPath("$[0].status").value("REPORTED"));
		asOfficer(get(url + "/timeline"))
			.andExpect(jsonPath("$.content[*].type",
					contains("RECORDED", "INCIDENT_LINKED", "INCIDENT_LINKED", "CASE_LINKED")))
			.andExpect(jsonPath("$.content[2].note", matchesPattern("INC-\\d{4}-0002: Network down again")))
			.andExpect(jsonPath("$.content[3].note", matchesPattern("IT-\\d{4}-0001: Cannot print")));
		asOfficer(get(problems()).param("incidentId", outage).param("sort", "problemNumber,asc"))
			.andExpect(jsonPath("$.content[*].title", contains("Core switch keeps failing", "The room has no ventilation")));
		// The incident and the case say nothing of it: they do not know problems.
		asOfficer(get(base(this.a) + "/incidents/" + outage + "/timeline"))
			.andExpect(jsonPath("$.content[*].type", contains("RECORDED")));
		asOfficer(get(base(this.a) + "/cases/" + caseId + "/timeline"))
			.andExpect(jsonPath("$.content[*].type", contains("REPORTED")));

		// Taking them off again.
		asOfficer(delete(url + "/incidents/" + again)).andExpect(status().isOk())
			.andExpect(jsonPath("$.incidentCount").value(1));
		asOfficer(delete(url + "/incidents/" + again)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("problem.incident-not-linked"));
		asOfficer(delete(url + "/cases/" + caseId)).andExpect(status().isOk())
			.andExpect(jsonPath("$.caseCount").value(0));
		asOfficer(delete(url + "/cases/" + caseId)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("problem.case-not-linked"));
		asOfficer(get(url + "/timeline?sort=occurredAt,desc&size=2"))
			.andExpect(jsonPath("$.content[*].type", contains("CASE_UNLINKED", "INCIDENT_UNLINKED")))
			.andExpect(jsonPath("$.content[1].note", matchesPattern("INC-\\d{4}-0002: Network down again")));
		// Taken off, it can be linked again; the other problem kept its own links.
		asOfficer(put(url + "/incidents/" + again)).andExpect(status().isOk())
			.andExpect(jsonPath("$.incidentCount").value(2));
		asOfficer(get(other + "/cases")).andExpect(jsonPath("$[*].id", contains(caseId)));

		asOfficer(put(url + "/incidents/" + UUID.randomUUID())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("incident.not-found"));
		asOfficer(put(url + "/cases/" + UUID.randomUUID())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		asOfficer(put(problems() + "/" + UUID.randomUUID() + "/incidents/" + outage)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("problem.not-found"));
		asOfficer(post(base(this.a) + "/incidents/" + again + "/withdraw").content("{\"reason\": \"A mistake\"}"))
			.andExpect(status().isOk());
		asOfficer(put(other + "/incidents/" + again)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("incident.withdrawn"));
	}

	// --- corrective actions ------------------------------------------------------------------

	@Test
	void actionsSayWhatByWhomAndByWhenAndEndDoneOrDropped() throws Exception {
		JoinedMember gone = join(this.a, "Nimal Silva", "STAFF");
		asAdminOf(this.a, post(base(this.a) + "/members/" + gone.membershipId() + "/suspend"))
			.andExpect(status().isOk());
		String url = problem("Core switch keeps failing");
		String other = problem("Something else");

		// Whoever is to do it need not be IT staff: buying a fan is for someone else.
		ResultActions asked = asOfficer(post(url + "/actions")
			.content(action("  Buy a rack fan.  ", this.staff.membershipId(), TODAY.plusDays(14))));
		String fan = id(asked);
		asked.andExpect(jsonPath("$.description").value("Buy a rack fan."))
			.andExpect(jsonPath("$.assignedTo.displayName").value("Sunil Fernando"))
			.andExpect(jsonPath("$.dueOn").value(TODAY.plusDays(14).toString()))
			.andExpect(jsonPath("$.status").value("OPEN"))
			.andExpect(jsonPath("$.overdue").value(false))
			.andExpect(jsonPath("$.addedBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.closedAt").doesNotExist())
			.andExpect(jsonPath("$.closedBy").doesNotExist())
			.andExpect(jsonPath("$.closedNote").doesNotExist())
			.andExpect(jsonPath("$.version").value(0));
		String supply = asked(url, "Replace the power supply.", TODAY);
		String survey = asked(url, "Survey the other racks.", TODAY.plusDays(30));

		for (String incomplete : new String[] { "{\"assignedTo\": \"%s\", \"dueOn\": \"%s\"}",
				"{\"description\": \" \", \"assignedTo\": \"%s\", \"dueOn\": \"%s\"}" }) {
			asOfficer(post(url + "/actions").content(incomplete.formatted(this.officer.membershipId(), TODAY)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("validation.failed"));
		}
		asOfficer(post(url + "/actions").content("{\"description\": \"x\", \"dueOn\": \"%s\"}".formatted(TODAY)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(post(url + "/actions")
			.content("{\"description\": \"x\", \"assignedTo\": \"%s\"}".formatted(this.officer.membershipId())))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(post(url + "/actions").content(action("x", this.officer.membershipId(), TODAY.minusDays(1))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("problem.action-due-in-past"));
		asOfficer(post(url + "/actions").content(action("x", UUID.randomUUID(), TODAY))).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("membership.not-found"));
		asOfficer(post(url + "/actions").content(action("x", gone.membershipId(), TODAY)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("problem.action-assignee-not-active"));
		asOfficer(post(problems() + "/" + UUID.randomUUID() + "/actions")
			.content(action("x", this.officer.membershipId(), TODAY)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("problem.not-found"));

		// Those due soonest first.
		asOfficer(get(url + "/actions")).andExpect(status().isOk())
			.andExpect(jsonPath("$[*].id", contains(supply, fan, survey)));
		asOfficer(get(url)).andExpect(jsonPath("$.openActionCount").value(3))
			// Asking for an action does not change what the problem says.
			.andExpect(jsonPath("$.version").value(0));

		// Changing what is asked, of whom, by when.
		asOfficer(put(url + "/actions/" + fan).content("""
				{"description": "Buy two rack fans.", "assignedTo": "%s", "dueOn": "%s", "version": 0}
				""".formatted(this.officer.membershipId(), TODAY.plusDays(21))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.description").value("Buy two rack fans."))
			.andExpect(jsonPath("$.assignedTo.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.dueOn").value(TODAY.plusDays(21).toString()))
			.andExpect(jsonPath("$.version").value(1));
		// The same again changes nothing; an older copy is refused.
		asOfficer(put(url + "/actions/" + fan).content("""
				{"description": "Buy two rack fans.", "assignedTo": "%s", "dueOn": "%s", "version": 1}
				""".formatted(this.officer.membershipId(), TODAY.plusDays(21))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(1));
		asOfficer(put(url + "/actions/" + fan).content("""
				{"description": "Too late", "assignedTo": "%s", "dueOn": "%s", "version": 0}
				""".formatted(this.officer.membershipId(), TODAY.plusDays(21))))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("problem.action-stale-version"));
		asOfficer(put(url + "/actions/" + fan).content("""
				{"description": "Buy two rack fans.", "assignedTo": "%s", "dueOn": "%s", "version": 1}
				""".formatted(this.officer.membershipId(), TODAY.minusDays(1))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("problem.action-due-in-past"));
		// An action belongs to its problem: under another one it does not exist.
		asOfficer(post(other + "/actions/" + fan + "/complete").content("{}")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("problem.action-not-found"));
		asOfficer(post(url + "/actions/" + UUID.randomUUID() + "/drop").content("{\"reason\": \"x\"}"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("problem.action-not-found"));

		// Done, with what came of it; dropped, with the reason.
		asOfficer(post(url + "/actions/" + supply + "/complete").content("{\"note\": \" Fitted on Monday. \"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DONE"))
			.andExpect(jsonPath("$.closedNote").value("Fitted on Monday."))
			.andExpect(jsonPath("$.closedBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.closedAt").exists())
			.andExpect(jsonPath("$.overdue").value(false));
		asOfficer(post(url + "/actions/" + survey + "/drop").content("{}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(post(url + "/actions/" + survey + "/drop").content("{\"reason\": \"The other racks are new.\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DROPPED"))
			.andExpect(jsonPath("$.closedNote").value("The other racks are new."));
		// After that an action is a record of what was decided.
		for (ResultActions refused : new ResultActions[] {
				asOfficer(post(url + "/actions/" + supply + "/complete").content("{}")),
				asOfficer(post(url + "/actions/" + supply + "/drop").content("{\"reason\": \"x\"}")),
				asOfficer(put(url + "/actions/" + survey).content("""
						{"description": "x", "assignedTo": "%s", "dueOn": "%s", "version": 1}
						""".formatted(this.officer.membershipId(), TODAY.plusDays(30)))) }) {
			refused.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("problem.action-closed"));
		}

		asOfficer(get(url)).andExpect(jsonPath("$.openActionCount").value(1));
		asOfficer(get(url + "/timeline"))
			.andExpect(jsonPath("$.content[*].type",
					contains("RECORDED", "ACTION_ADDED", "ACTION_ADDED", "ACTION_ADDED", "ACTION_CHANGED", "ACTION_DONE",
							"ACTION_DROPPED")))
			.andExpect(jsonPath("$.content[1].note")
				.value("Buy a rack fan (Sunil Fernando, by " + TODAY.plusDays(14) + ")"))
			.andExpect(jsonPath("$.content[4].note")
				.value("Buy two rack fans. Changed: reworded, was: Buy a rack fan; for Invited Person instead of"
						+ " Sunil Fernando; due " + TODAY.plusDays(21) + " instead of " + TODAY.plusDays(14)))
			.andExpect(jsonPath("$.content[5].note").value("Replace the power supply. Done: Fitted on Monday."))
			.andExpect(jsonPath("$.content[6].note").value("Survey the other racks. Dropped: The other racks are new."));
	}

	@Test
	void aProblemIsNotOverWhileSomethingIsStillToBeDone() throws Exception {
		String url = problem("Core switch keeps failing");
		String other = problem("Email keeps bouncing");
		move(url, "{\"status\": \"IDENTIFIED\", \"rootCause\": \"The power supply overheats.\"}")
			.andExpect(status().isOk());
		String fan = asked(url, "Fit a fan.", TODAY.plusDays(14));
		String late = asked(other, "Ask the provider.", TODAY.plusDays(2));
		// Time passes: the day the second action was due has gone by.
		TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> this.jdbcTemplate
			.update("UPDATE problem_action SET due_on = ? WHERE id = ?", TODAY.minusDays(3), UUID.fromString(late)));

		move(url, "{\"status\": \"RESOLVED\", \"resolution\": \"A fan was fitted.\"}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("problem.actions-open"))
			.andExpect(jsonPath("$.detail", matchesPattern(".*while 1 action is still open.*")));
		asOfficer(get(url)).andExpect(jsonPath("$.status").value("IDENTIFIED"));

		// Everything still to be done, across problems: the late one leads.
		asOfficer(get(problems() + "/open-actions")).andExpect(status().isOk())
			.andExpect(jsonPath("$[*].action.id", contains(late, fan)))
			.andExpect(jsonPath("$[0].action.overdue").value(true))
			.andExpect(jsonPath("$[0].action.description").value("Ask the provider."))
			.andExpect(jsonPath("$[0].problem.id").value(idOf(other)))
			.andExpect(jsonPath("$[0].problem.problemNumber", matchesPattern("PRB-\\d{4}-0002")))
			.andExpect(jsonPath("$[0].problem.title").value("Email keeps bouncing"))
			.andExpect(jsonPath("$[0].problem.status").value("OPEN"))
			.andExpect(jsonPath("$[1].action.overdue").value(false));
		asOfficer(get(other + "/actions")).andExpect(jsonPath("$[0].overdue").value(true));
		// A late action can still be reworded without being given a new day.
		asOfficer(put(other + "/actions/" + late).content("""
				{"description": "Ask the provider again.", "assignedTo": "%s", "dueOn": "%s", "version": 0}
				""".formatted(this.officer.membershipId(), TODAY.minusDays(3))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.overdue").value(true));

		asOfficer(post(url + "/actions/" + fan + "/complete").content("{}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.closedNote").doesNotExist());
		move(url, "{\"status\": \"RESOLVED\", \"resolution\": \"A fan was fitted.\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.openActionCount").value(0));
		// A resolved problem has nothing left to do; if it has, it is not resolved.
		asOfficer(post(url + "/actions").content(action("One more", this.officer.membershipId(), TODAY)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("problem.resolved"));
		move(url, "{\"status\": \"IDENTIFIED\", \"note\": \"It overheated again.\"}").andExpect(status().isOk());
		asked(url, "Move the switch.", TODAY.plusDays(5));
		asOfficer(get(problems() + "/open-actions")).andExpect(jsonPath("$", hasSize(2)));
	}

	// --- where trouble repeats ---------------------------------------------------------------

	@Test
	void assetsAndLocationsWhereTroubleRepeatsArePointedOut() throws Exception {
		String kandy = location(this.a, "KAN", "Kandy District Office");
		String printer = asset("HP LaserJet Pro M404dn");
		String quiet = asset("A printer that works");
		String first = reportedCase("Paper jam", printer);
		String second = reportedCase("Paper jam again", printer);
		reportedCase("Toner low", quiet);
		reportedCase("Toner low again", quiet);
		reportedCase("Nothing to do with an asset", null);
		String outage = incident("Network down", "NETWORK", this.polonnaruwa);
		String again = incident("Network down again", "NETWORK", this.polonnaruwa);
		incident("Email down", "EMAIL", this.polonnaruwa);
		incident("Network down in Kandy", "NETWORK", kandy);
		incident("Network trouble tied to no place", "NETWORK", null);

		// Twice is not yet a pattern.
		asOfficer(get(problems() + "/candidates")).andExpect(status().isOk())
			.andExpect(jsonPath("$.threshold").value(3))
			.andExpect(jsonPath("$.since").value(TODAY.minusMonths(6).toString()))
			.andExpect(jsonPath("$.assets", hasSize(0)))
			.andExpect(jsonPath("$.incidents", hasSize(0)));

		String third = reportedCase("Paper jam a third time", printer);
		String cancelled = reportedCase("Reported by mistake", quiet);
		asOfficer(post(base(this.a) + "/cases/" + cancelled + "/status")
			.content("{\"status\": \"CANCELLED\", \"note\": \"Reported by mistake\"}")).andExpect(status().isOk());
		String thirdOutage = incident("Network down a third time", "NETWORK", this.polonnaruwa);
		String mistaken = incident("Email down", "EMAIL", this.polonnaruwa);
		String alsoMistaken = incident("Email down", "EMAIL", this.polonnaruwa);
		asOfficer(post(base(this.a) + "/incidents/" + alsoMistaken + "/withdraw").content("{\"reason\": \"Twice\"}"))
			.andExpect(status().isOk());

		// Three times is. Cancelled cases and withdrawn incidents do not count.
		asOfficer(get(problems() + "/candidates")).andExpect(status().isOk())
			.andExpect(jsonPath("$.assets", hasSize(1)))
			.andExpect(jsonPath("$.assets[0].asset.id").value(printer))
			.andExpect(jsonPath("$.assets[0].asset.assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.assets[0].asset.description").value("HP LaserJet Pro M404dn"))
			.andExpect(jsonPath("$.assets[0].caseCount").value(3))
			.andExpect(jsonPath("$.assets[0].cases[*].id", contains(first, second, third)))
			.andExpect(jsonPath("$.assets[0].cases[0].title").value("Paper jam"))
			.andExpect(jsonPath("$.assets[0].cases[0].status").value("REPORTED"))
			.andExpect(jsonPath("$.assets[0].problems", hasSize(0)))
			.andExpect(jsonPath("$.incidents", hasSize(1)))
			.andExpect(jsonPath("$.incidents[0].category").value("NETWORK"))
			.andExpect(jsonPath("$.incidents[0].location.code").value("POL"))
			.andExpect(jsonPath("$.incidents[0].location.name").value("Polonnaruwa Rehabilitation Centre"))
			.andExpect(jsonPath("$.incidents[0].incidentCount").value(3))
			.andExpect(jsonPath("$.incidents[0].incidents[*].id", contains(outage, again, thirdOutage)))
			.andExpect(jsonPath("$.incidents[0].incidents[0].incidentNumber", matchesPattern("INC-\\d{4}-0001")))
			.andExpect(jsonPath("$.incidents[0].problems", hasSize(0)));

		// Once someone has asked why, the list says so: by the asset, by a case or by an incident.
		String aboutThePrinter = idOf(problems() + "/" + id(asOfficer(post(problems()).content("""
				{"title": "The printer keeps jamming", "description": "Three cases.", "category": "HARDWARE",
				 "assetId": "%s"}
				""".formatted(printer)))));
		String behindACase = idOf(problems() + "/" + id(asOfficer(post(problems()).content("""
				{"title": "Wrong paper is being bought", "description": "x", "category": "OTHER", "caseIds": ["%s"]}
				""".formatted(second)))));
		String behindTheOutages = problems() + "/" + id(asOfficer(post(problems()).content("""
				{"title": "Core switch keeps failing", "description": "x", "category": "NETWORK",
				 "incidentIds": ["%s", "%s"]}
				""".formatted(outage, thirdOutage))));
		String mistake = problems() + "/" + id(asOfficer(post(problems()).content("""
				{"title": "Entered twice", "description": "x", "category": "NETWORK", "incidentIds": ["%s"]}
				""".formatted(again))));
		asOfficer(post(mistake + "/withdraw").content("{\"reason\": \"Entered twice\"}")).andExpect(status().isOk());

		asOfficer(get(problems() + "/candidates"))
			.andExpect(jsonPath("$.assets[0].problems[*].id", contains(aboutThePrinter, behindACase)))
			.andExpect(jsonPath("$.assets[0].problems[0].problemNumber", matchesPattern("PRB-\\d{4}-0001")))
			.andExpect(jsonPath("$.assets[0].problems[0].title").value("The printer keeps jamming"))
			.andExpect(jsonPath("$.assets[0].problems[0].status").value("OPEN"))
			// A problem behind two of the incidents is named once; a withdrawn one not at all.
			.andExpect(jsonPath("$.incidents[0].problems[*].id", contains(idOf(behindTheOutages))));

		// A fourth email incident at the same place makes a second pattern; the busier one leads.
		incident("Email down yet again", "EMAIL", this.polonnaruwa);
		Assertions.assertThat(mistaken).isNotEqualTo(alsoMistaken);
		asOfficer(get(problems() + "/candidates"))
			.andExpect(jsonPath("$.incidents[*].category", contains("EMAIL", "NETWORK")))
			.andExpect(jsonPath("$.incidents[*].incidentCount", contains(3, 3)));
		asOfficer(post(base(this.a) + "/incidents/" + mistaken + "/withdraw").content("{\"reason\": \"Twice\"}"))
			.andExpect(status().isOk());
		asOfficer(get(problems() + "/candidates")).andExpect(jsonPath("$.incidents[*].category", contains("NETWORK")));

		// What happened long ago is not counted.
		TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> this.jdbcTemplate.update(
				"UPDATE incident SET started_at = now() - interval '7 months' WHERE id = ?", UUID.fromString(outage)));
		asOfficer(get(problems() + "/candidates")).andExpect(jsonPath("$.incidents", hasSize(0)))
			.andExpect(jsonPath("$.assets", hasSize(1)));
		// Nothing repeats in the other institution, whatever happens here.
		asAdminOf(this.b, get(base(this.b) + "/problems/candidates")).andExpect(status().isOk())
			.andExpect(jsonPath("$.assets", hasSize(0)))
			.andExpect(jsonPath("$.incidents", hasSize(0)));
	}

	// --- the asset a problem is about --------------------------------------------------------

	@Test
	void aProblemShowsInTheServiceHistoryOfTheAssetItIsAbout() throws Exception {
		String printer = asset("HP LaserJet Pro M404dn");
		String history = base(this.a) + "/assets/" + printer + "/service-history";
		String url = problems() + "/" + id(asOfficer(post(problems()).content("""
				{"title": "The printer keeps jamming", "description": "Three cases.", "category": "HARDWARE",
				 "assetId": "%s"}
				""".formatted(printer))));

		asOfficer(get(history)).andExpect(status().isOk())
			.andExpect(jsonPath("$[*].kind", contains("PROBLEM")))
			.andExpect(jsonPath("$[0].id").value(idOf(url)))
			.andExpect(jsonPath("$[0].reference", matchesPattern("PRB-\\d{4}-0001")))
			.andExpect(jsonPath("$[0].summary").value("The printer keeps jamming"))
			.andExpect(jsonPath("$[0].status").value("OPEN"))
			.andExpect(jsonPath("$[0].date").value(TODAY.toString()));
		move(url, "{\"status\": \"IDENTIFIED\", \"rootCause\": \"The rollers are worn.\"}").andExpect(status().isOk());
		asOfficer(get(history)).andExpect(jsonPath("$[0].status").value("IDENTIFIED"));
		asOfficer(get(problems()).param("assetId", printer)).andExpect(jsonPath("$.content", hasSize(1)));
	}

	// --- the database ------------------------------------------------------------------------

	/** The rules of links and actions hold even for SQL that skips the application. */
	@Test
	void theDatabaseHoldsTheRulesOfLinksAndActionsItself() throws Exception {
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		UUID incidentOfB = UUID.fromString(id(as(officerOfB.session(), post(base(this.b) + "/incidents").content("""
				{"title": "B's outage", "description": "x", "category": "NETWORK", "severity": "LOW"}
				"""))));
		UUID caseOfB = UUID.fromString(id(as(officerOfB.session(), post(base(this.b) + "/cases").content("""
				{"type": "SERVICE_REQUEST", "category": "NETWORK", "title": "B's case", "description": "Please help."}
				"""))));
		String url = problem("Core switch keeps failing");
		UUID problem = UUID.fromString(idOf(url));
		UUID outage = UUID.fromString(incident("Network down", "NETWORK", this.polonnaruwa));
		UUID caseId = UUID.fromString(reportedCase("Cannot print", null));
		asOfficer(put(url + "/incidents/" + outage)).andExpect(status().isOk());
		asOfficer(put(url + "/cases/" + caseId)).andExpect(status().isOk());
		UUID open = UUID.fromString(asked(url, "Fit a fan.", TODAY.plusDays(7)));
		UUID done = UUID.fromString(asked(url, "Ask the supplier.", TODAY.plusDays(7)));
		asOfficer(post(url + "/actions/" + done + "/complete").content("{}")).andExpect(status().isOk());
		UUID admin = TestData.adminId(this.jdbcTemplate);
		UUID me = this.officer.membershipId();
		String linkIncident = """
				INSERT INTO problem_incident (institution_id, problem_id, incident_id, linked_by, created_by, updated_by)
				VALUES (?, ?, ?, ?, ?, ?)
				""";
		String linkCase = """
				INSERT INTO problem_case (institution_id, problem_id, case_id, linked_by, created_by, updated_by)
				VALUES (?, ?, ?, ?, ?, ?)
				""";

		// An incident or case is on a problem once at a time, and only one of its own institution.
		refusedIn(this.a, linkIncident, "uq_problem_incident_current", this.a.id(), problem, outage, me, admin, admin);
		refusedIn(this.a, linkCase, "uq_problem_case_current", this.a.id(), problem, caseId, me, admin, admin);
		refusedIn(this.a, linkIncident, "fk_problem_incident_incident", this.a.id(), problem, incidentOfB, me, admin,
				admin);
		refusedIn(this.a, linkCase, "fk_problem_case_case", this.a.id(), problem, caseOfB, me, admin, admin);
		refusedIn(this.b, linkIncident, "row-level security", this.a.id(), problem, outage, officerOfB.membershipId(),
				admin, admin);
		refusedIn(this.a, "UPDATE problem_incident SET removed_at = now() WHERE problem_id = ?",
				"ck_problem_incident_removed", problem);
		refusedIn(this.a, "UPDATE problem_case SET removed_at = now() WHERE problem_id = ?", "ck_problem_case_removed",
				problem);

		// An action says what is to be done; an open one has not ended, an ended one says when and
		// by whom, and a dropped one says why.
		refusedIn(this.a,
				"UPDATE problem_action SET status = 'FORGOTTEN', closed_at = now(), closed_by = assigned_to WHERE id = ?",
				"ck_problem_action_status", open);
		refusedIn(this.a, "UPDATE problem_action SET description = ' ' WHERE id = ?", "ck_problem_action_description",
				open);
		refusedIn(this.a, "UPDATE problem_action SET status = 'DONE' WHERE id = ?", "ck_problem_action_closed", open);
		refusedIn(this.a, "UPDATE problem_action SET closed_at = now(), closed_by = ? WHERE id = ?",
				"ck_problem_action_closed", me, open);
		refusedIn(this.a, "UPDATE problem_action SET closed_note = 'Not yet' WHERE id = ?", "ck_problem_action_closed",
				open);
		refusedIn(this.a, "UPDATE problem_action SET status = 'OPEN' WHERE id = ?", "ck_problem_action_closed", done);
		refusedIn(this.a, "UPDATE problem_action SET closed_by = NULL WHERE id = ?", "ck_problem_action_closed", done);
		refusedIn(this.a, "UPDATE problem_action SET status = 'DROPPED' WHERE id = ?", "ck_problem_action_closed", done);
		refusedIn(this.a, "UPDATE problem_action SET due_on = NULL WHERE id = ?", "due_on", open);
		refusedIn(this.a, "UPDATE problem_action SET assigned_to = ? WHERE id = ?", "fk_problem_action_assigned_to",
				officerOfB.membershipId(), open);
		for (String attempt : new String[] { "DELETE FROM problem_incident", "DELETE FROM problem_case",
				"DELETE FROM problem_action" }) {
			refusedIn(this.a, attempt, "permission denied");
		}
		Integer changedByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.update("UPDATE problem_action SET description = 'Rewritten'"));
		Assertions.assertThat(changedByB).isZero();
		// Said properly, it is accepted.
		Assertions
			.assertThat(TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update(
							"UPDATE problem_action SET status = 'DROPPED', closed_at = now(), closed_by = ?,"
									+ " closed_note = 'No longer needed' WHERE id = ?",
							me, open)))
			.isEqualTo(1);
	}

	private void refusedIn(Institution institution, String sql, String expected, Object... arguments) {
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, institution.id(),
					() -> this.jdbcTemplate.update(sql, arguments)))
			.as(sql)
			.rootCause()
			.hasMessageContaining(expected);
	}

}
