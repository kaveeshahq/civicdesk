package com.civicdesk.problem;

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
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Writing problems down, finding and correcting them, end to end: the application and its real
 * database. Covers what a problem must say, what is refused, the list of known issues, who may
 * do what, and that none of it reaches across institutions.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class ProblemApiIT {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private Institution a;

	private Institution b;

	private JoinedMember officer;

	private String polonnaruwa;

	@BeforeEach
	void twoInstitutionsAnItOfficerAndALocation() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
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

	private static String idOf(String url) {
		return url.substring(url.lastIndexOf('/') + 1);
	}

	private String location(Institution institution, String code, String name) throws Exception {
		return id(asAdminOf(institution, post(base(institution) + "/locations")
			.content("{\"code\": \"%s\", \"name\": \"%s\", \"type\": \"CENTRE\"}".formatted(code, name))));
	}

	private String asset(String description) throws Exception {
		return id(asOfficer(post(base(this.a) + "/assets").content("""
				{"category": "NETWORK_DEVICE", "description": "%s", "locationId": "%s"}
				""".formatted(description, this.polonnaruwa))));
	}

	private String incident(String title) throws Exception {
		return id(asOfficer(post(base(this.a) + "/incidents").content("""
				{"title": "%s", "description": "Nobody can reach the file server.", "category": "NETWORK",
				 "severity": "HIGH", "locationIds": ["%s"]}
				""".formatted(title, this.polonnaruwa))));
	}

	private String reportedCase(MockHttpSession session, Institution institution, String title) throws Exception {
		return id(as(session, post(base(institution) + "/cases").content("""
				{"type": "SERVICE_REQUEST", "category": "NETWORK", "title": "%s", "description": "Please help."}
				""".formatted(title))));
	}

	/** The body of a problem with the given title, plus whatever else is to be said. */
	private static String problem(String title, String extra) {
		return "{\"title\": \"%s\", \"description\": \"It has gone down three times since October.\","
			.formatted(title) + " \"category\": \"NETWORK\"%s}".formatted((extra != null) ? ", " + extra : "");
	}

	private String recorded(String title, String extra) throws Exception {
		return problems() + "/" + id(asOfficer(post(problems()).content(problem(title, extra))));
	}

	private static String correction(String title, String extra, int version) {
		return ("{\"title\": \"%s\", \"description\": \"It has gone down three times since October.\","
				+ " \"category\": \"NETWORK\", \"knownIssue\": false%s, \"version\": %d}")
			.formatted(title, (extra != null) ? ", " + extra : "", version);
	}

	// --- writing one down --------------------------------------------------------------------

	@Test
	void aProblemIsWrittenDownWithTheNextNumberAndWhatMadeSomeoneNoticeIt() throws Exception {
		String theSwitch = asset("Cisco Catalyst 2960 switch");
		String first = incident("Network down at Polonnaruwa");
		String second = incident("Network down at Polonnaruwa again");
		String caseId = reportedCase(this.officer.session(), this.a, "No internet");

		ResultActions created = asOfficer(post(problems()).content("""
				{"title": "  Core switch keeps failing  ", "description": "It has gone down three times since October.",
				 "category": "HARDWARE", "assetId": "%s", "workaround": "  Restart the switch.  ", "knownIssue": true,
				 "incidentIds": ["%s", "%s", "%s"], "caseIds": ["%s"]}
				""".formatted(theSwitch, first, second, first, caseId)));

		String id = id(created);
		created.andExpect(header().string("Location", endsWith("/problems/" + id)))
			.andExpect(jsonPath("$.problemNumber", matchesPattern("PRB-\\d{4}-0001")))
			.andExpect(jsonPath("$.status").value("OPEN"))
			.andExpect(jsonPath("$.category").value("HARDWARE"))
			.andExpect(jsonPath("$.title").value("Core switch keeps failing"))
			.andExpect(jsonPath("$.rootCause").doesNotExist())
			.andExpect(jsonPath("$.workaround").value("Restart the switch."))
			.andExpect(jsonPath("$.knownIssue").value(true))
			.andExpect(jsonPath("$.asset.id").value(theSwitch))
			.andExpect(jsonPath("$.asset.assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.assignedTo.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.recordedBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.resolution").doesNotExist())
			.andExpect(jsonPath("$.withdrawnReason").doesNotExist())
			// An incident named twice is linked once.
			.andExpect(jsonPath("$.incidentCount").value(2))
			.andExpect(jsonPath("$.caseCount").value(1))
			.andExpect(jsonPath("$.openActionCount").value(0))
			.andExpect(jsonPath("$.nextStatuses", contains("INVESTIGATING", "IDENTIFIED")))
			.andExpect(jsonPath("$.version").value(0));

		String url = problems() + "/" + id;
		asOfficer(get(url)).andExpect(status().isOk())
			.andExpect(jsonPath("$.problemNumber", matchesPattern("PRB-\\d{4}-0001")));
		asOfficer(get(url + "/timeline"))
			.andExpect(jsonPath("$.content[*].type",
					contains("RECORDED", "INCIDENT_LINKED", "INCIDENT_LINKED", "CASE_LINKED")))
			.andExpect(jsonPath("$.content[0].toStatus").value("OPEN"))
			.andExpect(jsonPath("$.content[1].note", matchesPattern("INC-\\d{4}-0001: Network down at Polonnaruwa")))
			.andExpect(jsonPath("$.content[3].note", matchesPattern("IT-\\d{4}-0001: No internet")));
		asOfficer(get(url + "/incidents")).andExpect(jsonPath("$[*].id", contains(first, second)))
			.andExpect(jsonPath("$[0].status").value("OPEN"));
		asOfficer(get(url + "/cases")).andExpect(jsonPath("$[*].id", contains(caseId)));
		// The next one gets the next number; each institution counts for itself.
		asOfficer(post(problems()).content(problem("Email keeps bouncing", null))).andExpect(status().isCreated())
			.andExpect(jsonPath("$.problemNumber", matchesPattern("PRB-\\d{4}-0002")))
			.andExpect(jsonPath("$.knownIssue").value(false))
			.andExpect(jsonPath("$.asset").doesNotExist())
			.andExpect(jsonPath("$.workaround").doesNotExist())
			.andExpect(jsonPath("$.incidentCount").value(0));
		asAdminOf(this.b, post(base(this.b) + "/problems").content(problem("B's own trouble", null)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.problemNumber", matchesPattern("PRB-\\d{4}-0001")));
	}

	@Test
	void whatIsWrittenDownMustMakeSense() throws Exception {
		String withdrawn = incident("Entered by mistake");
		asOfficer(post(base(this.a) + "/incidents/" + withdrawn + "/withdraw").content("{\"reason\": \"A mistake\"}"))
			.andExpect(status().isOk());

		for (String incomplete : new String[] {
				"{\"description\": \"x\", \"category\": \"NETWORK\"}",
				"{\"title\": \" \", \"description\": \"x\", \"category\": \"NETWORK\"}",
				"{\"title\": \"x\", \"category\": \"NETWORK\"}", "{\"title\": \"x\", \"description\": \"x\"}",
				problem("x".repeat(201), null) }) {
			asOfficer(post(problems()).content(incomplete)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("validation.failed"));
		}
		for (String unreadable : new String[] { problem("x", "\"assetId\": \"AST-0001\""),
				problem("x", "\"incidentIds\": [\"INC-2026-0001\"]"),
				"{\"title\": \"x\", \"description\": \"x\", \"category\": \"WEATHER\"}" }) {
			asOfficer(post(problems()).content(unreadable)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("request.invalid"));
		}
		// A known issue tells people what to do meanwhile.
		asOfficer(post(problems()).content(problem("x", "\"knownIssue\": true"))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("problem.workaround-required"));
		asOfficer(post(problems()).content(problem("x", "\"assetId\": \"" + UUID.randomUUID() + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		asOfficer(post(problems()).content(problem("x", "\"incidentIds\": [\"" + UUID.randomUUID() + "\"]")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("incident.not-found"));
		asOfficer(post(problems()).content(problem("x", "\"caseIds\": [\"" + UUID.randomUUID() + "\"]")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		// No problem is behind an incident that never happened.
		asOfficer(post(problems()).content(problem("x", "\"incidentIds\": [\"" + withdrawn + "\"]")))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("incident.withdrawn"));

		// Nothing that was refused was written down, and none of it used up a number.
		asOfficer(get(problems())).andExpect(jsonPath("$.page.totalElements").value(0));
		asOfficer(post(problems()).content(problem("The first real one", null))).andExpect(status().isCreated())
			.andExpect(jsonPath("$.problemNumber", matchesPattern("PRB-\\d{4}-0001")));
	}

	// --- finding them ------------------------------------------------------------------------

	@Test
	void problemsAreFoundByWhatTheySayAndWhatTheyAreBehind() throws Exception {
		JoinedMember colleague = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		String theSwitch = asset("Cisco Catalyst 2960 switch");
		String outage = incident("Network down at Polonnaruwa");
		String caseId = reportedCase(this.officer.session(), this.a, "No internet");
		String network = recorded("Core switch keeps failing", "\"assetId\": \"" + theSwitch
				+ "\", \"workaround\": \"Restart it.\", \"knownIssue\": true, \"incidentIds\": [\"" + outage + "\"]");
		String email = recorded("Email keeps bouncing", "\"category\": \"EMAIL\", \"caseIds\": [\"" + caseId + "\"]");
		String printers = recorded("Printers lose their settings", "\"category\": \"SOFTWARE\"");
		asOfficer(put(email + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(colleague.membershipId())))
			.andExpect(status().isOk());
		asOfficer(post(printers + "/withdraw").content("{\"reason\": \"Entered twice\"}")).andExpect(status().isOk());

		// Most recently written down first.
		asOfficer(get(problems())).andExpect(status().isOk())
			.andExpect(jsonPath("$.page.totalElements").value(3))
			.andExpect(jsonPath("$.content[*].title",
					contains("Printers lose their settings", "Email keeps bouncing", "Core switch keeps failing")));
		asOfficer(get(problems()).param("sort", "problemNumber,asc"))
			.andExpect(jsonPath("$.content[0].title").value("Core switch keeps failing"));
		asOfficer(get(problems()).param("sort", "title")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));

		asOfficer(get(problems()).param("status", "WITHDRAWN"))
			.andExpect(jsonPath("$.content[*].title", contains("Printers lose their settings")));
		asOfficer(get(problems()).param("open", "true")).andExpect(jsonPath("$.page.totalElements").value(2));
		asOfficer(get(problems()).param("open", "false"))
			.andExpect(jsonPath("$.content[*].title", contains("Printers lose their settings")));
		asOfficer(get(problems()).param("category", "EMAIL"))
			.andExpect(jsonPath("$.content[*].title", contains("Email keeps bouncing")));
		asOfficer(get(problems()).param("knownIssue", "true"))
			.andExpect(jsonPath("$.content[*].title", contains("Core switch keeps failing")));
		asOfficer(get(problems()).param("assetId", theSwitch))
			.andExpect(jsonPath("$.content[*].title", contains("Core switch keeps failing")));
		asOfficer(get(problems()).param("assignedTo", colleague.membershipId().toString()))
			.andExpect(jsonPath("$.content[*].title", contains("Email keeps bouncing")));
		// From an incident or a case to the problems behind it.
		asOfficer(get(problems()).param("incidentId", outage))
			.andExpect(jsonPath("$.content[*].title", contains("Core switch keeps failing")));
		asOfficer(get(problems()).param("caseId", caseId))
			.andExpect(jsonPath("$.content[*].title", contains("Email keeps bouncing")));
		asOfficer(delete(network + "/incidents/" + outage)).andExpect(status().isOk());
		asOfficer(get(problems()).param("incidentId", outage)).andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(problems()).param("q", "BOUNCING"))
			.andExpect(jsonPath("$.content[*].title", contains("Email keeps bouncing")));
		asOfficer(get(problems()).param("q", "-0003"))
			.andExpect(jsonPath("$.content[*].title", contains("Printers lose their settings")));
		asOfficer(get(problems()).param("q", "100%")).andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(problems() + "/" + UUID.randomUUID())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("problem.not-found"));
	}

	// --- known issues ------------------------------------------------------------------------

	@Test
	void theKnownIssuesAreTheMarkedProblemsStillBeingWorkedOn() throws Exception {
		String theSwitch = asset("Cisco Catalyst 2960 switch");
		String known = recorded("Core switch keeps failing",
				"\"assetId\": \"" + theSwitch + "\", \"workaround\": \"Restart the switch.\", \"knownIssue\": true");
		recorded("Not marked", "\"workaround\": \"Wait.\"");
		String mistake = recorded("Marked by mistake", "\"workaround\": \"Nothing.\", \"knownIssue\": true");
		String over = recorded("Email keeps bouncing", "\"workaround\": \"Send it again.\", \"knownIssue\": true");
		asOfficer(post(mistake + "/withdraw").content("{\"reason\": \"Entered twice\"}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.knownIssue").value(false));

		asOfficer(get(problems() + "/known-issues")).andExpect(status().isOk())
			.andExpect(jsonPath("$[*].title", contains("Core switch keeps failing", "Email keeps bouncing")))
			.andExpect(jsonPath("$[0].id").value(idOf(known)))
			.andExpect(jsonPath("$[0].problemNumber", matchesPattern("PRB-\\d{4}-0001")))
			.andExpect(jsonPath("$[0].status").value("OPEN"))
			.andExpect(jsonPath("$[0].category").value("NETWORK"))
			.andExpect(jsonPath("$[0].workaround").value("Restart the switch."))
			.andExpect(jsonPath("$[0].rootCause").doesNotExist())
			.andExpect(jsonPath("$[0].asset.assetNumber").value("AST-0001"));

		// Once the cause is known the list says so; once it is dealt with there is nothing left to
		// recognise.
		asOfficer(post(over + "/status").content("{\"status\": \"IDENTIFIED\", \"rootCause\": \"The mailbox is full.\"}"))
			.andExpect(status().isOk());
		asOfficer(get(problems() + "/known-issues"))
			.andExpect(jsonPath("$[1].rootCause").value("The mailbox is full."))
			.andExpect(jsonPath("$[1].status").value("IDENTIFIED"));
		asOfficer(post(over + "/status").content("{\"status\": \"RESOLVED\", \"resolution\": \"A bigger mailbox.\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.knownIssue").value(true));
		asOfficer(get(problems() + "/known-issues"))
			.andExpect(jsonPath("$[*].title", contains("Core switch keeps failing")));
		asAdminOf(this.b, get(base(this.b) + "/problems/known-issues")).andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(0)));
	}

	// --- corrections -------------------------------------------------------------------------

	@Test
	void aCorrectionSaysWhatChangedAndSayingTheSameAgainChangesNothing() throws Exception {
		String theSwitch = asset("Cisco Catalyst 2960 switch");
		String url = recorded("Core switch keeps failing", null);

		// The same again: nothing changes, nothing is recorded.
		asOfficer(put(url).content(correction("Core switch keeps failing", null, 0))).andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(0));
		asOfficer(get(url + "/timeline")).andExpect(jsonPath("$.content", hasSize(1)));

		asOfficer(put(url).content("""
				{"title": "Core switch at Polonnaruwa keeps failing", "description": "Four times now.",
				 "category": "HARDWARE", "assetId": "%s", "workaround": "Restart the switch.", "knownIssue": true,
				 "version": 0}
				""".formatted(theSwitch)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.title").value("Core switch at Polonnaruwa keeps failing"))
			.andExpect(jsonPath("$.category").value("HARDWARE"))
			.andExpect(jsonPath("$.asset.assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.knownIssue").value(true))
			.andExpect(jsonPath("$.status").value("OPEN"))
			.andExpect(jsonPath("$.version").value(1));
		asOfficer(get(url + "/timeline")).andExpect(jsonPath("$.content[*].type", contains("RECORDED", "DETAILS_CHANGED")))
			.andExpect(jsonPath("$.content[1].note")
				.value("Title: Core switch keeps failing → Core switch at Polonnaruwa keeps failing; Description changed;"
						+ " Category: Network → Hardware; Asset: (none) → AST-0001; Workaround added;"
						+ " Known issue: no → yes"));

		// Working from an older copy is refused.
		asOfficer(put(url).content(correction("Too late", null, 0))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("problem.stale-version"));
		// A known issue cannot lose its workaround.
		asOfficer(put(url).content("""
				{"title": "x", "description": "x", "category": "HARDWARE", "knownIssue": true, "version": 1}
				"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("problem.workaround-required"));
		for (String incomplete : new String[] {
				"{\"title\": \"x\", \"description\": \"x\", \"category\": \"NETWORK\", \"version\": 1}",
				"{\"title\": \"x\", \"description\": \"x\", \"category\": \"NETWORK\", \"knownIssue\": false}" }) {
			asOfficer(put(url).content(incomplete)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("validation.failed"));
		}
		asOfficer(put(url).content(correction("x", "\"assetId\": \"" + UUID.randomUUID() + "\"", 1)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		asOfficer(put(problems() + "/" + UUID.randomUUID()).content(correction("x", null, 0)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("problem.not-found"));
		asOfficer(get(url)).andExpect(jsonPath("$.title").value("Core switch at Polonnaruwa keeps failing"))
			.andExpect(jsonPath("$.version").value(1));
	}

	@Test
	void theRootCauseIsSaidByIdentifyingItAndRewordedByCorrecting() throws Exception {
		String url = recorded("Core switch keeps failing", null);

		// A problem does not claim to know its cause before the cause is identified.
		asOfficer(put(url).content(correction("Core switch keeps failing", "\"rootCause\": \"Probably the heat.\"", 0)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("problem.root-cause-too-early"));
		asOfficer(post(url + "/status")
			.content("{\"status\": \"IDENTIFIED\", \"rootCause\": \"The power supply overheats.\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.rootCause").value("The power supply overheats."))
			.andExpect(jsonPath("$.version").value(1));

		// From then on it always says what the cause is; the wording can be put right.
		asOfficer(put(url).content(correction("Core switch keeps failing", null, 1))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("problem.root-cause-required"));
		asOfficer(put(url).content(correction("Core switch keeps failing",
				"\"rootCause\": \"The power supply overheats in the afternoon sun.\"", 1)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.rootCause").value("The power supply overheats in the afternoon sun."))
			.andExpect(jsonPath("$.status").value("IDENTIFIED"))
			.andExpect(jsonPath("$.version").value(2));
		asOfficer(get(url + "/timeline?sort=occurredAt,desc&size=1"))
			.andExpect(jsonPath("$.content[0].type").value("DETAILS_CHANGED"))
			.andExpect(jsonPath("$.content[0].note").value("Root cause reworded"));
	}

	// --- who may do what ---------------------------------------------------------------------

	@Test
	void onlyItStaffAndTheAdministratorSeeProblemsAndWorkOnThem() throws Exception {
		JoinedMember staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember manager = TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER");
		JoinedMember storeKeeper = TestInstitutions.join(this.mockMvc, this.a, "ASSET_MANAGER");
		String outage = incident("Network down at Polonnaruwa");
		String caseId = reportedCase(staff.session(), this.a, "No internet");
		String url = recorded("Core switch keeps failing", null);
		String action = id(asOfficer(post(url + "/actions").content("""
				{"description": "Fit a fan.", "assignedTo": "%s", "dueOn": "2099-01-31"}
				""".formatted(staff.membershipId()))));

		for (MockHttpSession outsider : new MockHttpSession[] { staff.session(), manager.session(),
				storeKeeper.session() }) {
			for (String readable : new String[] { problems(), problems() + "/known-issues", problems() + "/candidates",
					problems() + "/open-actions", url, url + "/timeline", url + "/incidents", url + "/cases",
					url + "/actions" }) {
				as(outsider, get(readable)).andExpect(status().isForbidden())
					.andExpect(jsonPath("$.code").value("auth.forbidden"));
			}
			as(outsider, post(problems()).content(problem("Planted", null))).andExpect(status().isForbidden());
			as(outsider, put(url).content(correction("Changed", null, 0))).andExpect(status().isForbidden());
			as(outsider, post(url + "/status").content("{\"status\": \"INVESTIGATING\"}"))
				.andExpect(status().isForbidden());
			as(outsider, put(url + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(staff.membershipId())))
				.andExpect(status().isForbidden());
			as(outsider, post(url + "/updates").content("{\"text\": \"Me too\"}")).andExpect(status().isForbidden());
			as(outsider, post(url + "/withdraw").content("{\"reason\": \"Mine\"}")).andExpect(status().isForbidden());
			as(outsider, put(url + "/incidents/" + outage)).andExpect(status().isForbidden());
			as(outsider, put(url + "/cases/" + caseId)).andExpect(status().isForbidden());
			as(outsider, post(url + "/actions").content("""
					{"description": "Mine", "assignedTo": "%s", "dueOn": "2099-01-31"}
					""".formatted(staff.membershipId()))).andExpect(status().isForbidden());
			// Not even whoever is to do an action may say it was done: that is for IT staff.
			as(outsider, post(url + "/actions/" + action + "/complete").content("{}"))
				.andExpect(status().isForbidden());
			as(outsider, post(url + "/actions/" + action + "/drop").content("{\"reason\": \"No\"}"))
				.andExpect(status().isForbidden());
			as(outsider, get(base(this.a) + "/membership"))
				.andExpect(jsonPath("$.permissions", not(hasItems("institution.problem.view"))));
		}
		this.mockMvc.perform(get(problems())).andExpect(status().isUnauthorized());
		this.mockMvc.perform(get(problems() + "/known-issues")).andExpect(status().isUnauthorized());
		// The platform administrator has no way into an institution's problems either.
		as(TestSessions.signInAsAdmin(this.mockMvc), get(problems())).andExpect(status().isForbidden());

		// The institution's administrator works on problems like IT staff.
		asAdminOf(this.a, post(url + "/updates").content("{\"text\": \"The supplier has been asked.\"}"))
			.andExpect(status().isCreated());
		asAdminOf(this.a, post(url + "/actions/" + action + "/complete").content("{}")).andExpect(status().isOk());
		asOfficer(get(url)).andExpect(jsonPath("$.title").value("Core switch keeps failing"))
			.andExpect(jsonPath("$.openActionCount").value(0));
		as(this.officer.session(), get(base(this.a) + "/membership"))
			.andExpect(jsonPath("$.permissions", hasItems("institution.problem.view", "institution.problem.manage")));
	}

	// --- keeping institutions apart ----------------------------------------------------------

	@Test
	void anotherInstitutionSeesAndTouchesNoneOfIt() throws Exception {
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		String theSwitch = asset("Cisco Catalyst 2960 switch");
		String outage = incident("Network down at Polonnaruwa");
		String caseId = reportedCase(this.officer.session(), this.a, "No internet");
		String url = recorded("Core switch keeps failing",
				"\"incidentIds\": [\"" + outage + "\"], \"caseIds\": [\"" + caseId + "\"]");
		String action = id(asOfficer(post(url + "/actions").content("""
				{"description": "Fit a fan.", "assignedTo": "%s", "dueOn": "2099-01-31"}
				""".formatted(this.officer.membershipId()))));
		String id = idOf(url);
		String inB = base(this.b) + "/problems";

		// A's addresses do not exist for B's officer.
		as(officerOfB.session(), get(problems())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(officerOfB.session(), get(url)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(officerOfB.session(), post(url + "/withdraw").content("{\"reason\": \"Mine\"}"))
			.andExpect(status().isNotFound());
		// Under B's own address, A's problem is not there either.
		for (String readable : new String[] { "", "/timeline", "/incidents", "/cases", "/actions" }) {
			as(officerOfB.session(), get(inB + "/" + id + readable)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("problem.not-found"));
		}
		as(officerOfB.session(), put(inB + "/" + id).content(correction("Taken over", null, 0)))
			.andExpect(status().isNotFound());
		as(officerOfB.session(), post(inB + "/" + id + "/status").content("{\"status\": \"INVESTIGATING\"}"))
			.andExpect(status().isNotFound());
		as(officerOfB.session(), post(inB + "/" + id + "/actions/" + action + "/complete").content("{}"))
			.andExpect(status().isNotFound());
		// B cannot say its problems are about A's assets, behind A's incidents or cases, or for A's
		// people to deal with.
		as(officerOfB.session(), post(inB).content(problem("B's trouble", "\"assetId\": \"" + theSwitch + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		as(officerOfB.session(), post(inB).content(problem("B's trouble", "\"incidentIds\": [\"" + outage + "\"]")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("incident.not-found"));
		as(officerOfB.session(), post(inB).content(problem("B's trouble", "\"caseIds\": [\"" + caseId + "\"]")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		String ofB = inB + "/" + id(as(officerOfB.session(), post(inB).content(problem("B's trouble", null))));
		as(officerOfB.session(), put(ofB + "/incidents/" + outage)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("incident.not-found"));
		as(officerOfB.session(), put(ofB + "/cases/" + caseId)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		as(officerOfB.session(),
				put(ofB + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(this.officer.membershipId())))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("membership.not-found"));
		as(officerOfB.session(), post(ofB + "/actions").content("""
				{"description": "Yours", "assignedTo": "%s", "dueOn": "2099-01-31"}
				""".formatted(this.officer.membershipId())))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("membership.not-found"));
		as(officerOfB.session(), get(inB)).andExpect(jsonPath("$.content[*].title", contains("B's trouble")));
		as(officerOfB.session(), get(inB).param("incidentId", outage)).andExpect(jsonPath("$.content", hasSize(0)));
		as(officerOfB.session(), get(inB + "/open-actions")).andExpect(jsonPath("$", hasSize(0)));

		// And the database agrees, whatever the application is asked.
		for (String table : new String[] { "problem", "problem_incident", "problem_case", "problem_action",
				"problem_activity", "problem_number" }) {
			Long seenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
					() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Long.class));
			Long seenByA = TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Long.class));
			Assertions.assertThat(seenByB)
				.as("B's rows in %s", table)
				.isEqualTo((table.equals("problem") || table.endsWith("activity") || table.endsWith("number")) ? 1 : 0);
			Assertions.assertThat(seenByA).as("A's rows in %s", table).isEqualTo(table.endsWith("activity") ? 4 : 1);
		}
		Integer changedByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.update("UPDATE problem SET title = 'Rewritten' WHERE id = ?", UUID.fromString(id)));
		Assertions.assertThat(changedByB).isZero();
		asOfficer(get(url)).andExpect(jsonPath("$.title").value("Core switch keeps failing"));
	}

	/** The rules of a problem hold even for SQL that skips the application. */
	@Test
	void theDatabaseHoldsTheRulesOfAProblemItself() throws Exception {
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		String officeOfB = location(this.b, "HO", "B's office");
		UUID assetOfB = UUID.fromString(id(as(officerOfB.session(), post(base(this.b) + "/assets").content("""
				{"category": "SERVER", "description": "B's server", "locationId": "%s"}
				""".formatted(officeOfB)))));
		UUID problem = UUID.fromString(idOf(recorded("Core switch keeps failing", null)));
		String identifiedUrl = recorded("Email keeps bouncing", null);
		asOfficer(post(identifiedUrl + "/status")
			.content("{\"status\": \"IDENTIFIED\", \"rootCause\": \"The mailbox is full.\"}"))
			.andExpect(status().isOk());
		UUID identified = UUID.fromString(idOf(identifiedUrl));

		refusedIn(this.a, "UPDATE problem SET status = 'HOPELESS' WHERE id = ?", "ck_problem_status", problem);
		refusedIn(this.a, "UPDATE problem SET category = 'WEATHER' WHERE id = ?", "ck_problem_category", problem);
		refusedIn(this.a, "UPDATE problem SET title = '  ' WHERE id = ?", "ck_problem_title", problem);
		refusedIn(this.a, "UPDATE problem SET description = ' ' WHERE id = ?", "ck_problem_description", problem);
		// A problem does not claim to know its cause before it is identified, and always says it
		// afterwards.
		refusedIn(this.a, "UPDATE problem SET root_cause = 'A guess' WHERE id = ?", "ck_problem_root_cause", problem);
		refusedIn(this.a, "UPDATE problem SET status = 'IDENTIFIED' WHERE id = ?", "ck_problem_root_cause", problem);
		refusedIn(this.a, "UPDATE problem SET root_cause = NULL WHERE id = ?", "ck_problem_root_cause", identified);
		refusedIn(this.a, "UPDATE problem SET root_cause = '  ' WHERE id = ?", "ck_problem_root_cause", identified);
		// One that is resolved says what was done; one that is not has no resolution.
		refusedIn(this.a, "UPDATE problem SET status = 'RESOLVED' WHERE id = ?", "ck_problem_resolved", identified);
		refusedIn(this.a, "UPDATE problem SET status = 'CLOSED' WHERE id = ?", "ck_problem_resolved", identified);
		refusedIn(this.a, "UPDATE problem SET resolution = 'Fixed' WHERE id = ?", "ck_problem_resolved", identified);
		// A known issue says what to do meanwhile.
		refusedIn(this.a, "UPDATE problem SET known_issue = true WHERE id = ?", "ck_problem_known_issue", problem);
		refusedIn(this.a, "UPDATE problem SET workaround = ' ' WHERE id = ?", "ck_problem_known_issue", problem);
		// Exactly the withdrawn problems give a reason.
		refusedIn(this.a, "UPDATE problem SET status = 'WITHDRAWN' WHERE id = ?", "ck_problem_withdrawn_reason",
				problem);
		refusedIn(this.a, "UPDATE problem SET withdrawn_reason = 'A mistake' WHERE id = ?",
				"ck_problem_withdrawn_reason", problem);
		// A problem of A cannot be about an asset or belong to a member of B.
		refusedIn(this.a, "UPDATE problem SET asset_id = ? WHERE id = ?", "fk_problem_asset", assetOfB, problem);
		refusedIn(this.a, "UPDATE problem SET assigned_to = ? WHERE id = ?", "fk_problem_assigned_to",
				officerOfB.membershipId(), problem);
		refusedIn(this.a, "UPDATE problem SET problem_number = (SELECT problem_number FROM problem WHERE id = ?)"
				+ " WHERE id = ?", "uq_problem_number", identified, problem);
		// The timeline can be added to but never rewritten, and nothing can be erased.
		refusedIn(this.a,
				"INSERT INTO problem_activity (institution_id, problem_id, activity_type, actor) VALUES (?, ?, 'GOSSIP', ?)",
				"ck_problem_activity_type", this.a.id(), problem, this.officer.membershipId());
		for (String attempt : new String[] { "UPDATE problem_activity SET note = 'rewritten'",
				"DELETE FROM problem_activity", "DELETE FROM problem", "DELETE FROM problem_number" }) {
			refusedIn(this.a, attempt, "permission denied");
		}
		// Said properly, it is accepted: the rules are not simply refusing everything.
		Assertions
			.assertThat(TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> this.jdbcTemplate.update(
					"UPDATE problem SET status = 'RESOLVED', resolution = 'A bigger mailbox.' WHERE id = ?", identified)))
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
