package com.civicdesk.incident;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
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
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThan;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Following incidents through, end to end: the application and its real database. Covers the
 * stages an incident goes through and what each asks for, how long things were down, who is
 * responsible, progress updates, withdrawing one entered by mistake, the cases that are part
 * of an incident and what their own timelines are told.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class IncidentWorkflowIT {

	private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);

	private static final Instant TWO_HOURS_AGO = NOW.minus(2, ChronoUnit.HOURS);

	private static final Instant AN_HOUR_AGO = NOW.minus(1, ChronoUnit.HOURS);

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
		this.staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		this.polonnaruwa = location(this.a, "POL", "Polonnaruwa Rehabilitation Centre");
	}

	private static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	private String incidents() {
		return base(this.a) + "/incidents";
	}

	private String cases() {
		return base(this.a) + "/cases";
	}

	private ResultActions as(MockHttpSession session, MockHttpServletRequestBuilder request) throws Exception {
		return this.mockMvc.perform(request.session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	private ResultActions asOfficer(MockHttpServletRequestBuilder request) throws Exception {
		return as(this.officer.session(), request);
	}

	private ResultActions asStaff(MockHttpServletRequestBuilder request) throws Exception {
		return as(this.staff.session(), request);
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

	/** Writes down an incident that began two hours ago and returns its URL. */
	private String incident(String title) throws Exception {
		return incidents() + "/" + id(asOfficer(post(incidents()).content("""
				{"title": "%s", "description": "Nobody can reach the file server.", "category": "NETWORK",
				 "severity": "HIGH", "startedAt": "%s", "locationIds": ["%s"]}
				""".formatted(title, TWO_HOURS_AGO, this.polonnaruwa))));
	}

	/** A member of staff reports a case; returns its id. */
	private String reported(MockHttpSession session, String title) throws Exception {
		return id(as(session, post(cases()).content("""
				{"type": "SERVICE_REQUEST", "category": "NETWORK", "title": "%s", "description": "Please help."}
				""".formatted(title))));
	}

	private ResultActions move(String url, String body) throws Exception {
		return asOfficer(post(url + "/status").content(body));
	}

	private ResultActions caseTimeline(String caseId) throws Exception {
		return asOfficer(get(cases() + "/" + caseId + "/timeline"));
	}

	// --- stages ------------------------------------------------------------------------------

	@Test
	void anIncidentGoesThroughItsStagesAndSaysHowLongThingsWereDown() throws Exception {
		String url = incident("Network down at Polonnaruwa");

		move(url, "{\"status\": \"INVESTIGATING\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("INVESTIGATING"))
			.andExpect(jsonPath("$.restoredAt").doesNotExist())
			.andExpect(jsonPath("$.nextStatuses", contains("MITIGATED", "RESOLVED")));

		// A workaround has to be said, so that people know what to do meanwhile.
		move(url, "{\"status\": \"MITIGATED\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("incident.note-required"));
		move(url, "{\"status\": \"MITIGATED\", \"note\": \"  Use the spare switch.  \", \"restoredAt\": \"%s\"}"
			.formatted(AN_HOUR_AGO))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("MITIGATED"))
			.andExpect(jsonPath("$.restoredAt").value(AN_HOUR_AGO.toString()))
			.andExpect(jsonPath("$.downtimeMinutes").value(60))
			.andExpect(jsonPath("$.resolution").doesNotExist())
			.andExpect(jsonPath("$.nextStatuses", contains("INVESTIGATING", "RESOLVED")));

		// Resolving says what put it right. Things already worked by the workaround, so they
		// did not start working again just now.
		move(url, "{\"status\": \"RESOLVED\", \"note\": \"Done\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("incident.resolution-required"));
		move(url, "{\"status\": \"RESOLVED\", \"resolution\": \" The failed switch was replaced. \"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RESOLVED"))
			.andExpect(jsonPath("$.resolution").value("The failed switch was replaced."))
			.andExpect(jsonPath("$.restoredAt").value(AN_HOUR_AGO.toString()))
			.andExpect(jsonPath("$.downtimeMinutes").value(60))
			.andExpect(jsonPath("$.nextStatuses", contains("INVESTIGATING", "CLOSED")));

		move(url, "{\"status\": \"CLOSED\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CLOSED"))
			.andExpect(jsonPath("$.resolution").value("The failed switch was replaced."))
			.andExpect(jsonPath("$.downtimeMinutes").value(60))
			.andExpect(jsonPath("$.nextStatuses", hasSize(0)));

		asOfficer(get(url + "/timeline")).andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].type",
					contains("RECORDED", "STATUS_CHANGED", "STATUS_CHANGED", "STATUS_CHANGED", "STATUS_CHANGED")))
			.andExpect(jsonPath("$.content[*].toStatus", contains("OPEN", "INVESTIGATING", "MITIGATED", "RESOLVED", "CLOSED")))
			.andExpect(jsonPath("$.content[1].fromStatus").value("OPEN"))
			.andExpect(jsonPath("$.content[1].note").doesNotExist())
			.andExpect(jsonPath("$.content[2].note").value("Use the spare switch."))
			.andExpect(jsonPath("$.content[3].note").value("The failed switch was replaced."))
			.andExpect(jsonPath("$.content[4].fromStatus").value("RESOLVED"));

		// A closed incident is finished: nothing about it changes any more.
		String caseId = reported(this.staff.session(), "No internet");
		for (ResultActions refused : new ResultActions[] { move(url, "{\"status\": \"INVESTIGATING\", \"note\": \"Again\"}"),
				asOfficer(post(url + "/updates").content("{\"text\": \"One more thing\"}")),
				asOfficer(post(url + "/withdraw").content("{\"reason\": \"A mistake after all\"}")),
				asOfficer(put(url + "/assignee")
					.content("{\"membershipId\": \"%s\"}".formatted(this.officer.membershipId()))),
				asOfficer(put(url + "/cases/" + caseId)), asOfficer(delete(url + "/cases/" + caseId)),
				asOfficer(put(url).content("""
						{"title": "Rewritten", "description": "x", "category": "NETWORK", "severity": "HIGH",
						 "major": false, "startedAt": "%s", "locationIds": [], "version": %d}
						""".formatted(TWO_HOURS_AGO, (Integer) read(asOfficer(get(url)), "$.version")))) }) {
			refused.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("incident.closed"));
		}
		asOfficer(get(url)).andExpect(jsonPath("$.status").value("CLOSED"))
			.andExpect(jsonPath("$.title").value("Network down at Polonnaruwa"));
		asOfficer(get(incidents() + "/current")).andExpect(jsonPath("$", hasSize(0)));
	}

	@Test
	void anIncidentOnlyMovesWhereItsStageAllows() throws Exception {
		String url = incident("Network down at Polonnaruwa");

		for (String notFromOpen : new String[] { "OPEN", "CLOSED", "WITHDRAWN" }) {
			move(url, "{\"status\": \"%s\", \"note\": \"x\", \"resolution\": \"x\"}".formatted(notFromOpen))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("incident.invalid-status-transition"));
		}
		move(url, "{\"note\": \"Where to?\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		move(url, "{\"status\": \"ON_FIRE\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));
		move(incidents() + "/" + UUID.randomUUID(), "{\"status\": \"INVESTIGATING\"}").andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("incident.not-found"));
		// An incident can be put right at once, without the stages in between.
		move(url, "{\"status\": \"RESOLVED\", \"resolution\": \"The cable had come loose.\"}").andExpect(status().isOk());
		for (String notFromResolved : new String[] { "OPEN", "MITIGATED", "RESOLVED" }) {
			move(url, "{\"status\": \"%s\", \"note\": \"x\", \"resolution\": \"x\"}".formatted(notFromResolved))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("incident.invalid-status-transition"));
		}
		asOfficer(get(url)).andExpect(jsonPath("$.status").value("RESOLVED"))
			.andExpect(jsonPath("$.resolution").value("The cable had come loose."));
		asOfficer(get(url + "/timeline")).andExpect(jsonPath("$.content", hasSize(2)));
	}

	@Test
	void whenThingsWorkedAgainIsWhatWasSaidOrElseNow() throws Exception {
		String url = incident("Network down at Polonnaruwa");

		// Nothing works again in the future, or before it stopped working.
		move(url, "{\"status\": \"MITIGATED\", \"note\": \"Spare switch\", \"restoredAt\": \"%s\"}"
			.formatted(NOW.plus(1, ChronoUnit.HOURS)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("incident.time-in-future"));
		move(url, "{\"status\": \"RESOLVED\", \"resolution\": \"Replaced\", \"restoredAt\": \"%s\"}"
			.formatted(TWO_HOURS_AGO.minusSeconds(1)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("incident.restored-before-started"));
		asOfficer(get(url)).andExpect(jsonPath("$.status").value("OPEN"));

		// Left out, things work again now: two hours after they stopped.
		move(url, "{\"status\": \"MITIGATED\", \"note\": \"Spare switch\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.downtimeMinutes", greaterThanOrEqualTo(120)))
			.andExpect(jsonPath("$.downtimeMinutes", lessThan(140)));
		// Said when resolving, the time replaces the one from the workaround.
		move(url, "{\"status\": \"RESOLVED\", \"resolution\": \"Replaced\", \"restoredAt\": \"%s\"}".formatted(AN_HOUR_AGO))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.restoredAt").value(AN_HOUR_AGO.toString()))
			.andExpect(jsonPath("$.downtimeMinutes").value(60));
		// While things work, the disruption cannot be said to have begun after they did.
		Integer version = read(asOfficer(get(url)), "$.version");
		asOfficer(put(url).content("""
				{"title": "Network down at Polonnaruwa", "description": "Nobody can reach the file server.",
				 "category": "NETWORK", "severity": "HIGH", "major": false, "startedAt": "%s",
				 "locationIds": ["%s"], "version": %d}
				""".formatted(AN_HOUR_AGO.plus(30, ChronoUnit.MINUTES), this.polonnaruwa, version)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("incident.restored-before-started"));
		asOfficer(get(url)).andExpect(jsonPath("$.startedAt").value(TWO_HOURS_AGO.toString()));

		// It broke again: looking into it once more needs a reason, and takes back what was said
		// about things working.
		move(url, "{\"status\": \"INVESTIGATING\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("incident.note-required"));
		move(url, "{\"status\": \"INVESTIGATING\", \"note\": \"Down again since the power cut.\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("INVESTIGATING"))
			.andExpect(jsonPath("$.restoredAt").doesNotExist())
			.andExpect(jsonPath("$.downtimeMinutes").doesNotExist())
			.andExpect(jsonPath("$.resolution").doesNotExist());
		asOfficer(get(incidents() + "/current")).andExpect(jsonPath("$[*].status", contains("INVESTIGATING")));
		// A time sent with a move that says nothing about things working is not used.
		move(url, "{\"status\": \"MITIGATED\", \"note\": \"Spare switch again\"}").andExpect(status().isOk());
		move(url, "{\"status\": \"INVESTIGATING\", \"note\": \"Not good enough\", \"restoredAt\": \"%s\"}"
			.formatted(AN_HOUR_AGO))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.restoredAt").doesNotExist());
		asOfficer(get(url + "/timeline?sort=occurredAt,desc&size=1"))
			.andExpect(jsonPath("$.content[0].fromStatus").value("MITIGATED"))
			.andExpect(jsonPath("$.content[0].toStatus").value("INVESTIGATING"))
			.andExpect(jsonPath("$.content[0].note").value("Not good enough"));
	}

	// --- entered by mistake ------------------------------------------------------------------

	@Test
	void anIncidentEnteredByMistakeIsWithdrawnWithItsReasonAndLetsItsCasesGo() throws Exception {
		String mistake = incident("Entered twice");
		String real = incident("Network down at Polonnaruwa");
		String caseId = reported(this.staff.session(), "No internet");
		asOfficer(put(mistake + "/cases/" + caseId)).andExpect(status().isOk())
			.andExpect(jsonPath("$.caseCount").value(1));

		asOfficer(post(mistake + "/withdraw").content("{\"reason\": \"  \"}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(post(mistake + "/withdraw").content("{\"reason\": \" Entered twice, see the other one. \"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("WITHDRAWN"))
			.andExpect(jsonPath("$.withdrawnReason").value("Entered twice, see the other one."))
			.andExpect(jsonPath("$.caseCount").value(0))
			.andExpect(jsonPath("$.nextStatuses", hasSize(0)));

		// It stays on record, but is not something that is disrupted.
		asOfficer(get(incidents()).param("status", "WITHDRAWN"))
			.andExpect(jsonPath("$.content[*].title", contains("Entered twice")));
		asOfficer(get(incidents() + "/current")).andExpect(jsonPath("$[*].title", contains("Network down at Polonnaruwa")));
		asOfficer(get(mistake + "/timeline"))
			.andExpect(jsonPath("$.content[*].type", contains("RECORDED", "CASE_LINKED", "WITHDRAWN")))
			.andExpect(jsonPath("$.content[2].note").value("Entered twice, see the other one."));
		asOfficer(get(mistake + "/cases")).andExpect(jsonPath("$", hasSize(0)));
		// The case is told, is free again, and can be made part of the right incident.
		caseTimeline(caseId)
			.andExpect(jsonPath("$.content[*].type", contains("REPORTED", "INCIDENT_LINKED", "INCIDENT_WITHDRAWN")))
			.andExpect(jsonPath("$.content[2].note", matchesPattern(
					"INC-\\d{4}-0001: Entered twice\\. The incident was entered by mistake; this case is no longer part of it\\.")));
		asStaff(get(cases() + "/" + caseId + "/incident")).andExpect(status().isNoContent());
		asOfficer(put(real + "/cases/" + caseId)).andExpect(status().isOk()).andExpect(jsonPath("$.caseCount").value(1));

		// Withdrawn is final.
		for (ResultActions refused : new ResultActions[] {
				asOfficer(post(mistake + "/withdraw").content("{\"reason\": \"Again\"}")),
				move(mistake, "{\"status\": \"INVESTIGATING\"}"),
				asOfficer(post(mistake + "/updates").content("{\"text\": \"Still here\"}")),
				asOfficer(put(mistake + "/cases/" + reported(this.staff.session(), "Another"))) }) {
			refused.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("incident.withdrawn"));
		}
		// One that was put right can still turn out to have been a mistake.
		move(real, "{\"status\": \"RESOLVED\", \"resolution\": \"Replaced\"}").andExpect(status().isOk());
		asOfficer(post(real + "/withdraw").content("{\"reason\": \"It was the same as last week's\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("WITHDRAWN"));
	}

	// --- who is responsible ------------------------------------------------------------------

	@Test
	void someoneIsAlwaysResponsibleAndOnlyActiveItStaffCanBe() throws Exception {
		JoinedMember kumari = join(this.a, "Kumari Perera", "IT_OFFICER");
		JoinedMember gone = join(this.a, "Nimal Silva", "IT_OFFICER");
		asAdminOf(this.a, post(base(this.a) + "/members/" + gone.membershipId() + "/suspend"))
			.andExpect(status().isOk());
		String administrator = read(asAdminOf(this.a, get(base(this.a) + "/membership")), "$.membershipId");
		String url = incident("Network down at Polonnaruwa");

		asOfficer(put(url + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(kumari.membershipId())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.assignedTo.membershipId").value(kumari.membershipId().toString()))
			.andExpect(jsonPath("$.assignedTo.displayName").value("Kumari Perera"))
			.andExpect(jsonPath("$.recordedBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.version").value(1));
		// Naming whoever already is responsible changes nothing.
		asOfficer(put(url + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(kumari.membershipId())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(1));
		asOfficer(get(url + "/timeline")).andExpect(jsonPath("$.content[*].type", contains("RECORDED", "ASSIGNED")))
			.andExpect(jsonPath("$.content[1].note").value("Invited Person → Kumari Perera"))
			.andExpect(jsonPath("$.content[1].actor.membershipId").value(this.officer.membershipId().toString()));
		asOfficer(get(incidents()).param("assignedTo", kumari.membershipId().toString()))
			.andExpect(jsonPath("$.content", hasSize(1)));

		asOfficer(put(url + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(this.staff.membershipId())))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("incident.assignee-not-eligible"));
		asOfficer(put(url + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(gone.membershipId())))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("incident.assignee-not-eligible"));
		asOfficer(put(url + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(UUID.randomUUID())))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("membership.not-found"));
		asOfficer(put(url + "/assignee").content("{}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(get(url)).andExpect(jsonPath("$.assignedTo.displayName").value("Kumari Perera"));

		// The institution's administrator handles incidents too, so can be responsible for one.
		as(kumari.session(), put(url + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(administrator)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.assignedTo.membershipId").value(administrator));
	}

	// --- progress updates --------------------------------------------------------------------

	@Test
	void progressUpdatesBuildAHistoryThatIsOnlyAddedTo() throws Exception {
		String url = incident("Network down at Polonnaruwa");

		ResultActions first = asOfficer(post(url + "/updates").content("{\"text\": \"  The supplier has been called.  \"}"));
		first.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").exists())
			.andExpect(jsonPath("$.type").value("UPDATE"))
			.andExpect(jsonPath("$.note").value("The supplier has been called."))
			.andExpect(jsonPath("$.actor.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.occurredAt").exists())
			.andExpect(jsonPath("$.fromStatus").doesNotExist());
		asAdminOf(this.a, post(url + "/updates").content("{\"text\": \"A new switch arrives tomorrow.\"}"))
			.andExpect(status().isCreated());
		for (String empty : new String[] { "{}", "{\"text\": \"   \"}",
				"{\"text\": \"%s\"}".formatted("x".repeat(4001)) }) {
			asOfficer(post(url + "/updates").content(empty)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("validation.failed"));
		}
		asOfficer(post(incidents() + "/" + UUID.randomUUID() + "/updates").content("{\"text\": \"Hello\"}"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("incident.not-found"));

		// Oldest first unless asked otherwise.
		asOfficer(get(url + "/timeline")).andExpect(status().isOk())
			.andExpect(jsonPath("$.page.totalElements").value(3))
			.andExpect(jsonPath("$.content[*].type", contains("RECORDED", "UPDATE", "UPDATE")))
			.andExpect(jsonPath("$.content[*].note",
					contains(null, "The supplier has been called.", "A new switch arrives tomorrow.")));
		asOfficer(get(url + "/timeline").param("sort", "occurredAt,desc").param("size", "2"))
			.andExpect(jsonPath("$.content[*].note",
					contains("A new switch arrives tomorrow.", "The supplier has been called.")))
			.andExpect(jsonPath("$.page.totalPages").value(2));
		asOfficer(get(url + "/timeline").param("sort", "note")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
		asOfficer(get(incidents() + "/" + UUID.randomUUID() + "/timeline")).andExpect(status().isNotFound());
		// An update says something about the incident; it does not change the incident.
		asOfficer(get(url)).andExpect(jsonPath("$.version").value(0)).andExpect(jsonPath("$.status").value("OPEN"));
	}

	// --- the cases that are part of an incident ----------------------------------------------

	@Test
	void casesAreMadePartOfAnIncidentAndBothTimelinesSaySo() throws Exception {
		String url = incident("Network down at Polonnaruwa");
		String other = incident("Email not working");
		String first = reported(this.staff.session(), "No internet");
		String second = reported(this.officer.session(), "Cannot print to the network printer");

		asOfficer(put(url + "/cases/" + first)).andExpect(status().isOk())
			.andExpect(jsonPath("$.caseCount").value(1))
			.andExpect(jsonPath("$.status").value("OPEN"));
		asOfficer(put(url + "/cases/" + second)).andExpect(status().isOk()).andExpect(jsonPath("$.caseCount").value(2));
		// Saying it again changes nothing.
		asOfficer(put(url + "/cases/" + first)).andExpect(status().isOk()).andExpect(jsonPath("$.caseCount").value(2));

		asOfficer(get(url + "/cases")).andExpect(status().isOk())
			.andExpect(jsonPath("$[*].id", contains(first, second)))
			.andExpect(jsonPath("$[0].caseNumber", matchesPattern("IT-\\d{4}-0001")))
			.andExpect(jsonPath("$[0].title").value("No internet"))
			.andExpect(jsonPath("$[0].status").value("REPORTED"))
			.andExpect(jsonPath("$[0].linkedAt").exists());
		asOfficer(get(url + "/timeline"))
			.andExpect(jsonPath("$.content[*].type", contains("RECORDED", "CASE_LINKED", "CASE_LINKED")))
			.andExpect(jsonPath("$.content[1].note", matchesPattern("IT-\\d{4}-0001: No internet")));
		caseTimeline(first).andExpect(jsonPath("$.content[*].type", contains("REPORTED", "INCIDENT_LINKED")))
			.andExpect(jsonPath("$.content[1].note", matchesPattern("INC-\\d{4}-0001: Network down at Polonnaruwa")))
			.andExpect(jsonPath("$.content[1].actor.membershipId").value(this.officer.membershipId().toString()));
		// Whoever reported the case reads it there too.
		asStaff(get(cases() + "/" + first + "/timeline"))
			.andExpect(jsonPath("$.content[*].type", contains("REPORTED", "INCIDENT_LINKED")));

		// A case is part of one incident at a time.
		asOfficer(put(other + "/cases/" + first)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("incident.case-already-linked"))
			.andExpect(jsonPath("$.detail", matchesPattern(".*IT-\\d{4}-0001 is already part of INC-\\d{4}-0001.*")));
		asOfficer(delete(other + "/cases/" + first)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("incident.case-not-linked"));
		asOfficer(put(url + "/cases/" + UUID.randomUUID())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		asOfficer(put(incidents() + "/" + UUID.randomUUID() + "/cases/" + first)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("incident.not-found"));

		// Taken off, it is free to be part of another.
		asOfficer(delete(url + "/cases/" + first)).andExpect(status().isOk())
			.andExpect(jsonPath("$.caseCount").value(1));
		asOfficer(delete(url + "/cases/" + first)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("incident.case-not-linked"));
		asOfficer(get(url + "/cases")).andExpect(jsonPath("$[*].id", contains(second)));
		asOfficer(get(url + "/timeline?sort=occurredAt,desc&size=1"))
			.andExpect(jsonPath("$.content[0].type").value("CASE_UNLINKED"))
			.andExpect(jsonPath("$.content[0].note", matchesPattern("IT-\\d{4}-0001: No internet")));
		asOfficer(put(other + "/cases/" + first)).andExpect(status().isOk()).andExpect(jsonPath("$.caseCount").value(1));
		caseTimeline(first)
			.andExpect(jsonPath("$.content[*].type",
					contains("REPORTED", "INCIDENT_LINKED", "INCIDENT_UNLINKED", "INCIDENT_LINKED")))
			.andExpect(jsonPath("$.content[3].note", matchesPattern("INC-\\d{4}-0002: Email not working")));
		// Being part of an incident never moves the case.
		asOfficer(get(cases() + "/" + first)).andExpect(jsonPath("$.status").value("REPORTED"));
	}

	@Test
	void theCasesAreToldWhenThingsWorkAgainButAreNeverMoved() throws Exception {
		String url = incident("Network down at Polonnaruwa");
		String caseId = reported(this.staff.session(), "No internet");
		String untouched = reported(this.staff.session(), "Something else entirely");
		asOfficer(put(url + "/cases/" + caseId)).andExpect(status().isOk());

		// Being looked into is not news for the people affected.
		move(url, "{\"status\": \"INVESTIGATING\", \"note\": \"On it\"}").andExpect(status().isOk());
		move(url, "{\"status\": \"MITIGATED\", \"note\": \"Use the spare switch in room 4.\"}").andExpect(status().isOk());
		move(url, "{\"status\": \"INVESTIGATING\", \"note\": \"The spare switch failed too.\"}").andExpect(status().isOk());
		move(url, "{\"status\": \"RESOLVED\", \"resolution\": \"%s\"}".formatted("Replaced. ".repeat(150).strip()))
			.andExpect(status().isOk());
		move(url, "{\"status\": \"CLOSED\"}").andExpect(status().isOk()).andExpect(jsonPath("$.caseCount").value(1));

		asStaff(get(cases() + "/" + caseId + "/timeline")).andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].type",
					contains("REPORTED", "INCIDENT_LINKED", "INCIDENT_MITIGATED", "INCIDENT_REOPENED", "INCIDENT_RESOLVED")))
			.andExpect(jsonPath("$.content[2].note", matchesPattern(
					"INC-\\d{4}-0001: Network down at Polonnaruwa\\. Things work again for now\\. Use the spare switch in room 4\\.")))
			.andExpect(jsonPath("$.content[3].note", matchesPattern(
					"INC-\\d{4}-0001: Network down at Polonnaruwa\\. Being looked into again\\. The spare switch failed too\\.")))
			// A long account is cut short on the case; the incident has all of it.
			.andExpect(jsonPath("$.content[4].note", startsWith("INC-")))
			.andExpect(jsonPath("$.content[4].note", matchesPattern("(?s).*Network down at Polonnaruwa\\. Resolved\\. Replaced\\..*")))
			.andExpect(jsonPath("$.content[4].note", endsWith("…")))
			.andExpect(jsonPath("$.content[4].actor.membershipId").value(this.officer.membershipId().toString()));
		asOfficer(get(url)).andExpect(jsonPath("$.resolution", endsWith("Replaced.")));
		// Resolving the incident does not close the cases: each is finished in its own time.
		asOfficer(get(cases() + "/" + caseId)).andExpect(jsonPath("$.status").value("REPORTED"));
		// A closed incident keeps its cases, and a case that is no part of it hears nothing.
		asOfficer(get(url + "/cases")).andExpect(jsonPath("$[*].id", contains(caseId)));
		caseTimeline(untouched).andExpect(jsonPath("$.content[*].type", contains("REPORTED")));
	}

	@Test
	void whoeverFollowsACaseSeesItsIncidentInShort() throws Exception {
		JoinedMember stranger = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		String url = incident("Network down at Polonnaruwa");
		String caseId = reported(this.staff.session(), "No internet");
		String ofCase = cases() + "/" + caseId + "/incident";

		asStaff(get(ofCase)).andExpect(status().isNoContent());
		asOfficer(put(url + "/cases/" + caseId)).andExpect(status().isOk());

		asStaff(get(ofCase)).andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(idOf(url)))
			.andExpect(jsonPath("$.incidentNumber", matchesPattern("INC-\\d{4}-0001")))
			.andExpect(jsonPath("$.title").value("Network down at Polonnaruwa"))
			.andExpect(jsonPath("$.status").value("OPEN"))
			.andExpect(jsonPath("$.severity").value("HIGH"))
			.andExpect(jsonPath("$.startedAt").value(TWO_HOURS_AGO.toString()))
			.andExpect(jsonPath("$.locations[*].name", contains("Polonnaruwa Rehabilitation Centre")))
			.andExpect(jsonPath("$.description").doesNotExist())
			.andExpect(jsonPath("$.assignedTo").doesNotExist());
		// The incident itself stays out of reach for a member of staff.
		asStaff(get(url)).andExpect(status().isForbidden());
		// Once it is put right, the case still says which incident it was part of.
		move(url, "{\"status\": \"RESOLVED\", \"resolution\": \"Replaced\"}").andExpect(status().isOk());
		asStaff(get(ofCase)).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RESOLVED"))
			.andExpect(jsonPath("$.restoredAt").exists());

		// A case someone may not see does not exist for them, with or without an incident.
		as(stranger.session(), get(ofCase)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		asOfficer(get(cases() + "/" + UUID.randomUUID() + "/incident")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		this.mockMvc.perform(get(ofCase)).andExpect(status().isUnauthorized());
		as(officerOfB.session(), get(ofCase)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(officerOfB.session(), get(base(this.b) + "/cases/" + caseId + "/incident")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
	}

	// --- the asset at fault ------------------------------------------------------------------

	@Test
	void anIncidentShowsInTheServiceHistoryOfTheAssetAtFault() throws Exception {
		String assetId = id(asOfficer(post(base(this.a) + "/assets").content("""
				{"category": "NETWORK_DEVICE", "description": "Cisco Catalyst 2960 switch", "locationId": "%s"}
				""".formatted(this.polonnaruwa))));
		String history = base(this.a) + "/assets/" + assetId + "/service-history";
		String url = incidents() + "/" + id(asOfficer(post(incidents()).content("""
				{"title": "Network down at Polonnaruwa", "description": "The switch has failed.", "category": "NETWORK",
				 "severity": "HIGH", "startedAt": "%s", "assetId": "%s"}
				""".formatted(TWO_HOURS_AGO, assetId))));

		asOfficer(get(history)).andExpect(status().isOk())
			.andExpect(jsonPath("$[*].kind", contains("INCIDENT")))
			.andExpect(jsonPath("$[0].id").value(idOf(url)))
			.andExpect(jsonPath("$[0].reference", matchesPattern("INC-\\d{4}-0001")))
			.andExpect(jsonPath("$[0].summary").value("Network down at Polonnaruwa"))
			.andExpect(jsonPath("$[0].status").value("OPEN"))
			.andExpect(jsonPath("$[0].date")
				.value(LocalDate.ofInstant(TWO_HOURS_AGO, ZoneId.of("Asia/Colombo")).toString()));
		move(url, "{\"status\": \"RESOLVED\", \"resolution\": \"Replaced\"}").andExpect(status().isOk());
		asOfficer(get(history)).andExpect(jsonPath("$[0].status").value("RESOLVED"));
		// The register describes the asset; the incident shows it as the register has it now.
		asOfficer(get(url)).andExpect(jsonPath("$.asset.assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.asset.description").value("Cisco Catalyst 2960 switch"));
	}

	// --- the database ------------------------------------------------------------------------

	/** The rules of belonging to an incident hold even for SQL that skips the application. */
	@Test
	void theDatabaseHoldsTheRulesOfCasesInIncidentsItself() throws Exception {
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		UUID caseOfB = UUID.fromString(id(as(officerOfB.session(), post(base(this.b) + "/cases").content("""
				{"type": "SERVICE_REQUEST", "category": "NETWORK", "title": "B's case", "description": "Please help."}
				"""))));
		UUID incident = UUID.fromString(idOf(incident("Network down at Polonnaruwa")));
		UUID other = UUID.fromString(idOf(incident("Email not working")));
		UUID caseId = UUID.fromString(reported(this.staff.session(), "No internet"));
		asOfficer(put(incidents() + "/" + incident + "/cases/" + caseId)).andExpect(status().isOk());
		UUID admin = TestData.adminId(this.jdbcTemplate);
		UUID linker = this.officer.membershipId();
		String link = """
				INSERT INTO incident_case (institution_id, incident_id, case_id, linked_by, created_by, updated_by)
				VALUES (?, ?, ?, ?, ?, ?)
				""";

		// A case is part of one incident at a time, even if the second link is to another incident.
		refusedIn(this.a, link, "uq_incident_case_current", this.a.id(), other, caseId, linker, admin, admin);
		// An incident of A cannot gather a case of B, and B cannot write into A.
		refusedIn(this.a, link, "fk_incident_case_case", this.a.id(), incident, caseOfB, linker, admin, admin);
		refusedIn(this.b, link, "row-level security", this.a.id(), other, caseId, officerOfB.membershipId(), admin,
				admin);
		// Taking a case off says who did it.
		refusedIn(this.a, "UPDATE incident_case SET removed_at = now() WHERE case_id = ?", "ck_incident_case_removed",
				caseId);
		refusedIn(this.a, "DELETE FROM incident_case", "permission denied");
		// What incidents told the timeline of a case cannot be rewritten afterwards.
		refusedIn(this.a,
				"UPDATE service_case_activity SET activity_type = 'INCIDENT_EXPLODED' WHERE case_id = ?",
				"permission denied", caseId);
		Long seenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM incident_case", Long.class));
		Assertions.assertThat(seenByB).isZero();
		// Taken off properly, the case can be linked again.
		Assertions
			.assertThat(TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update(
							"UPDATE incident_case SET removed_at = now(), removed_by = ? WHERE case_id = ?", linker, caseId)))
			.isEqualTo(1);
		Assertions
			.assertThat(TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update(link, this.a.id(), other, caseId, linker, admin, admin)))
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
