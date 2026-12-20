package com.civicdesk.incident;

import java.time.Instant;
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
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Writing incidents down, finding and correcting them, end to end: the application and its
 * real database. Covers what an incident must say, what is refused, what every member sees of
 * what is disrupted right now, who may do what, and that none of it reaches across
 * institutions.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class IncidentApiIT {

	private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);

	private static final Instant TWO_HOURS_AGO = NOW.minus(2, ChronoUnit.HOURS);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private Institution a;

	private Institution b;

	private JoinedMember officer;

	private String headOffice;

	private String polonnaruwa;

	@BeforeEach
	void twoInstitutionsAnItOfficerAndTwoLocations() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		this.headOffice = location(this.a, "HO", "Head Office");
		this.polonnaruwa = location(this.a, "POL", "Polonnaruwa Rehabilitation Centre");
	}

	private static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	private String incidents() {
		return base(this.a) + "/incidents";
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

	private String location(Institution institution, String code, String name) throws Exception {
		return id(asAdminOf(institution, post(base(institution) + "/locations")
			.content("{\"code\": \"%s\", \"name\": \"%s\", \"type\": \"CENTRE\"}".formatted(code, name))));
	}

	private String asset(String description) throws Exception {
		return id(asOfficer(post(base(this.a) + "/assets").content("""
				{"category": "NETWORK_DEVICE", "description": "%s", "locationId": "%s"}
				""".formatted(description, this.headOffice))));
	}

	/** The body of an incident with the given title, plus whatever else is to be said. */
	private static String incident(String title, String extra) {
		return "{\"title\": \"%s\", \"description\": \"Nobody can reach the file server.\", \"category\": \"NETWORK\","
			.formatted(title) + " \"severity\": \"HIGH\"%s}".formatted((extra != null) ? ", " + extra : "");
	}

	private String recorded(String title, String extra) throws Exception {
		return incidents() + "/" + id(asOfficer(post(incidents()).content(incident(title, extra))));
	}

	private static String locations(String... ids) {
		return "\"locationIds\": [" + ((ids.length > 0) ? "\"" + String.join("\", \"", ids) + "\"" : "") + "]";
	}

	private static String correction(String title, String extra, int version) {
		return ("{\"title\": \"%s\", \"description\": \"Nobody can reach the file server.\", \"category\": \"NETWORK\","
				+ " \"severity\": \"HIGH\", \"major\": false, \"startedAt\": \"%s\"%s, \"version\": %d}")
			.formatted(title, TWO_HOURS_AGO, (extra != null) ? ", " + extra : "", version);
	}

	// --- writing one down --------------------------------------------------------------------

	@Test
	void anIncidentIsWrittenDownWithTheNextNumberAndBelongsToWhoeverWroteIt() throws Exception {
		String switchAtFault = asset("Cisco Catalyst 2960 switch");

		ResultActions created = asOfficer(post(incidents()).content("""
				{"title": "  Network down at Polonnaruwa  ", "description": "Nobody at the centre can reach the file server.",
				 "category": "NETWORK", "severity": "CRITICAL", "major": true, "startedAt": "%s",
				 "locationIds": ["%s", "%s"], "assetId": "%s"}
				""".formatted(TWO_HOURS_AGO, this.polonnaruwa, this.headOffice, switchAtFault)));

		String id = id(created);
		created.andExpect(header().string("Location", endsWith("/incidents/" + id)))
			.andExpect(jsonPath("$.incidentNumber", matchesPattern("INC-\\d{4}-0001")))
			.andExpect(jsonPath("$.status").value("OPEN"))
			.andExpect(jsonPath("$.category").value("NETWORK"))
			.andExpect(jsonPath("$.severity").value("CRITICAL"))
			.andExpect(jsonPath("$.major").value(true))
			.andExpect(jsonPath("$.title").value("Network down at Polonnaruwa"))
			.andExpect(jsonPath("$.startedAt").value(TWO_HOURS_AGO.toString()))
			.andExpect(jsonPath("$.restoredAt").doesNotExist())
			.andExpect(jsonPath("$.downtimeMinutes").doesNotExist())
			// By name, whatever order they were given in.
			.andExpect(jsonPath("$.locations[*].code", contains("HO", "POL")))
			.andExpect(jsonPath("$.locations[1].name").value("Polonnaruwa Rehabilitation Centre"))
			.andExpect(jsonPath("$.asset.id").value(switchAtFault))
			.andExpect(jsonPath("$.asset.assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.asset.description").value("Cisco Catalyst 2960 switch"))
			.andExpect(jsonPath("$.assignedTo.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.recordedBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.resolution").doesNotExist())
			.andExpect(jsonPath("$.withdrawnReason").doesNotExist())
			.andExpect(jsonPath("$.caseCount").value(0))
			.andExpect(jsonPath("$.nextStatuses", contains("INVESTIGATING", "MITIGATED", "RESOLVED")))
			.andExpect(jsonPath("$.version").value(0));

		asOfficer(get(incidents() + "/" + id)).andExpect(status().isOk())
			.andExpect(jsonPath("$.incidentNumber", matchesPattern("INC-\\d{4}-0001")));
		asOfficer(get(incidents() + "/" + id + "/timeline")).andExpect(jsonPath("$.content[*].type", contains("RECORDED")))
			.andExpect(jsonPath("$.content[0].toStatus").value("OPEN"))
			.andExpect(jsonPath("$.content[0].fromStatus").doesNotExist())
			.andExpect(jsonPath("$.content[0].actor.membershipId").value(this.officer.membershipId().toString()));
		// The next one gets the next number; each institution counts for itself.
		asOfficer(post(incidents()).content(incident("Email not working", null))).andExpect(status().isCreated())
			.andExpect(jsonPath("$.incidentNumber", matchesPattern("INC-\\d{4}-0002")));
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		as(officerOfB.session(), post(base(this.b) + "/incidents").content(incident("B's own trouble", null)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.incidentNumber", matchesPattern("INC-\\d{4}-0001")));
	}

	@Test
	void anIncidentNeedsOnlyWhatItIsAndHowBad() throws Exception {
		Instant before = Instant.now().minusSeconds(1);

		ResultActions created = asOfficer(post(incidents()).content(incident("Email not working", null)));

		created.andExpect(status().isCreated())
			.andExpect(jsonPath("$.major").value(false))
			.andExpect(jsonPath("$.locations", hasSize(0)))
			.andExpect(jsonPath("$.asset").doesNotExist());
		// Left out, the disruption began now.
		Instant startedAt = Instant.parse(read(created, "$.startedAt"));
		Assertions.assertThat(startedAt).isBetween(before, Instant.now().plusSeconds(1));
	}

	@Test
	void whatIsWrittenDownMustMakeSense() throws Exception {
		String disposed = asset("An old switch");
		asOfficer(post(base(this.a) + "/assets/" + disposed + "/dispose").content("""
				{"disposedOn": "%s", "method": "CONDEMNED", "reason": "Beyond repair."}
				""".formatted(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Colombo"))))).andExpect(status().isOk());
		String closedLocation = location(this.a, "OLD", "Closed centre");
		asAdminOf(this.a, post(base(this.a) + "/locations/" + closedLocation + "/deactivate"))
			.andExpect(status().isOk());

		for (String incomplete : new String[] {
				"{\"description\": \"x\", \"category\": \"NETWORK\", \"severity\": \"HIGH\"}",
				"{\"title\": \" \", \"description\": \"x\", \"category\": \"NETWORK\", \"severity\": \"HIGH\"}",
				"{\"title\": \"x\", \"category\": \"NETWORK\", \"severity\": \"HIGH\"}",
				"{\"title\": \"x\", \"description\": \"x\", \"severity\": \"HIGH\"}",
				"{\"title\": \"x\", \"description\": \"x\", \"category\": \"NETWORK\"}",
				incident("x".repeat(201), null) }) {
			asOfficer(post(incidents()).content(incomplete)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("validation.failed"));
		}
		for (String unreadable : new String[] { incident("x", "\"startedAt\": \"this morning\""),
				incident("x", "\"locationIds\": [\"HO\"]"), incident("x", "\"assetId\": \"AST-0001\""),
				"{\"title\": \"x\", \"description\": \"x\", \"category\": \"WEATHER\", \"severity\": \"HIGH\"}",
				"{\"title\": \"x\", \"description\": \"x\", \"category\": \"NETWORK\", \"severity\": \"TERRIBLE\"}" }) {
			asOfficer(post(incidents()).content(unreadable)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("request.invalid"));
		}
		asOfficer(post(incidents()).content(incident("x", "\"startedAt\": \"%s\"".formatted(NOW.plusSeconds(3600)))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("incident.time-in-future"));
		asOfficer(post(incidents()).content(incident("x", locations(UUID.randomUUID().toString()))))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("location.not-found"));
		asOfficer(post(incidents()).content(incident("x", locations(this.headOffice, closedLocation))))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("location.inactive"));
		asOfficer(post(incidents()).content(incident("x", "\"assetId\": \"" + UUID.randomUUID() + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		asOfficer(post(incidents()).content(incident("x", "\"assetId\": \"" + disposed + "\"")))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.disposed"));

		// Nothing that was refused was written down, and none of it used up a number.
		asOfficer(get(incidents())).andExpect(jsonPath("$.page.totalElements").value(0));
		asOfficer(post(incidents()).content(incident("The first real one", null))).andExpect(status().isCreated())
			.andExpect(jsonPath("$.incidentNumber", matchesPattern("INC-\\d{4}-0001")));
	}

	// --- finding them ------------------------------------------------------------------------

	@Test
	void incidentsAreFoundByWhatTheySay() throws Exception {
		JoinedMember colleague = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		String switchAtFault = asset("Cisco Catalyst 2960 switch");
		String network = recorded("Network down at Polonnaruwa",
				"\"major\": true, " + locations(this.polonnaruwa) + ", \"assetId\": \"" + switchAtFault + "\"");
		String email = recorded("Email not working", "\"category\": \"EMAIL\", \"severity\": \"MEDIUM\", "
				+ locations(this.headOffice, this.polonnaruwa));
		String virus = recorded("Virus on the accounts computers", "\"category\": \"SECURITY\", \"severity\": \"LOW\"");
		asOfficer(put(email + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(colleague.membershipId())))
			.andExpect(status().isOk());
		asOfficer(post(virus + "/status").content("{\"status\": \"RESOLVED\", \"resolution\": \"Cleaned.\"}"))
			.andExpect(status().isOk());

		// Most recently written down first.
		asOfficer(get(incidents())).andExpect(status().isOk())
			.andExpect(jsonPath("$.page.totalElements").value(3))
			.andExpect(jsonPath("$.content[*].title",
					contains("Virus on the accounts computers", "Email not working", "Network down at Polonnaruwa")));
		asOfficer(get(incidents()).param("sort", "incidentNumber,asc"))
			.andExpect(jsonPath("$.content[0].title").value("Network down at Polonnaruwa"));
		asOfficer(get(incidents()).param("sort", "title")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));

		asOfficer(get(incidents()).param("status", "RESOLVED"))
			.andExpect(jsonPath("$.content[*].title", contains("Virus on the accounts computers")));
		asOfficer(get(incidents()).param("open", "true")).andExpect(jsonPath("$.page.totalElements").value(2));
		asOfficer(get(incidents()).param("open", "false"))
			.andExpect(jsonPath("$.content[*].title", contains("Virus on the accounts computers")));
		asOfficer(get(incidents()).param("category", "EMAIL"))
			.andExpect(jsonPath("$.content[*].title", contains("Email not working")));
		asOfficer(get(incidents()).param("severity", "HIGH"))
			.andExpect(jsonPath("$.content[*].title", contains("Network down at Polonnaruwa")));
		asOfficer(get(incidents()).param("major", "true"))
			.andExpect(jsonPath("$.content[*].title", contains("Network down at Polonnaruwa")));
		asOfficer(get(incidents()).param("major", "false")).andExpect(jsonPath("$.page.totalElements").value(2));
		asOfficer(get(incidents()).param("locationId", this.polonnaruwa))
			.andExpect(jsonPath("$.content[*].title", contains("Email not working", "Network down at Polonnaruwa")));
		asOfficer(get(incidents()).param("locationId", this.headOffice))
			.andExpect(jsonPath("$.content[*].title", contains("Email not working")));
		asOfficer(get(incidents()).param("assetId", switchAtFault))
			.andExpect(jsonPath("$.content[*].title", contains("Network down at Polonnaruwa")));
		asOfficer(get(incidents()).param("assignedTo", colleague.membershipId().toString()))
			.andExpect(jsonPath("$.content[*].title", contains("Email not working")));
		asOfficer(get(incidents()).param("q", "POLONNARUWA"))
			.andExpect(jsonPath("$.content[*].title", contains("Network down at Polonnaruwa")));
		asOfficer(get(incidents()).param("q", "-0002")).andExpect(jsonPath("$.content[*].title", contains("Email not working")));
		asOfficer(get(incidents()).param("q", "100%")).andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(incidents()).param("major", "true").param("category", "EMAIL"))
			.andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(incidents() + "/" + UUID.randomUUID())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("incident.not-found"));
		Assertions.assertThat(network).isNotEqualTo(email);
	}

	// --- what is disrupted right now ---------------------------------------------------------

	@Test
	void everyMemberSeesInShortWhatIsDisruptedRightNow() throws Exception {
		JoinedMember staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		recorded("A printer queue that is slow", "\"severity\": \"LOW\"");
		recorded("Internet slow everywhere", "\"severity\": \"MEDIUM\", \"major\": true");
		String network = recorded("Network down at Polonnaruwa",
				"\"severity\": \"CRITICAL\", \"startedAt\": \"%s\", ".formatted(TWO_HOURS_AGO) + locations(this.polonnaruwa));
		String mitigated = recorded("Email not working", "\"severity\": \"CRITICAL\"");
		String over = recorded("Already put right", null);
		String mistake = recorded("Entered twice", null);
		asOfficer(post(mitigated + "/status").content("{\"status\": \"MITIGATED\", \"note\": \"Use webmail.\"}"))
			.andExpect(status().isOk());
		asOfficer(post(over + "/status").content("{\"status\": \"RESOLVED\", \"resolution\": \"Restarted.\"}"))
			.andExpect(status().isOk());
		asOfficer(post(mistake + "/withdraw").content("{\"reason\": \"Entered twice\"}")).andExpect(status().isOk());

		as(staff.session(), get(incidents() + "/current")).andExpect(status().isOk())
			// Major first, then the most severe, then the most recent; what is over is not listed.
			.andExpect(jsonPath("$[*].title",
					contains("Internet slow everywhere", "Email not working", "Network down at Polonnaruwa",
							"A printer queue that is slow")))
			.andExpect(jsonPath("$[1].status").value("MITIGATED"))
			.andExpect(jsonPath("$[1].restoredAt").exists())
			.andExpect(jsonPath("$[2].incidentNumber", matchesPattern("INC-\\d{4}-0003")))
			.andExpect(jsonPath("$[2].severity").value("CRITICAL"))
			.andExpect(jsonPath("$[2].category").value("NETWORK"))
			.andExpect(jsonPath("$[2].major").value(false))
			.andExpect(jsonPath("$[2].startedAt").value(TWO_HOURS_AGO.toString()))
			.andExpect(jsonPath("$[2].locations[*].name", contains("Polonnaruwa Rehabilitation Centre")))
			// In short: who is on it and what was written about it stay with IT staff.
			.andExpect(jsonPath("$[2].description").doesNotExist())
			.andExpect(jsonPath("$[2].assignedTo").doesNotExist())
			.andExpect(jsonPath("$[2].caseCount").doesNotExist());
		as(staff.session(), get(base(this.a) + "/membership"))
			.andExpect(jsonPath("$.permissions", hasItems("institution.incident.view-current")));
		// That list is all a member of staff sees of incidents.
		as(staff.session(), get(network)).andExpect(status().isForbidden());
		// Nothing is disrupted in the other institution.
		asAdminOf(this.b, get(base(this.b) + "/incidents/current")).andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(0)));
	}

	// --- corrections -------------------------------------------------------------------------

	@Test
	void aCorrectionSaysWhatChangedAndSayingTheSameAgainChangesNothing() throws Exception {
		String kandy = location(this.a, "KAN", "Kandy District Office");
		String switchAtFault = asset("Cisco Catalyst 2960 switch");
		String url = recorded("Network down at Polonnaruwa",
				"\"startedAt\": \"%s\", ".formatted(TWO_HOURS_AGO) + locations(this.polonnaruwa, this.headOffice));

		// The same again: nothing changes, nothing is recorded.
		asOfficer(put(url).content(correction("Network down at Polonnaruwa", locations(this.headOffice, this.polonnaruwa), 0)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(0));
		asOfficer(get(url + "/timeline")).andExpect(jsonPath("$.content", hasSize(1)));

		asOfficer(put(url).content("""
				{"title": "Network and phones down at Polonnaruwa", "description": "The switch has failed.",
				 "category": "SERVER", "severity": "CRITICAL", "major": true, "startedAt": "%s",
				 "locationIds": ["%s", "%s"], "assetId": "%s", "version": 0}
				""".formatted(TWO_HOURS_AGO, this.polonnaruwa, kandy, switchAtFault)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.title").value("Network and phones down at Polonnaruwa"))
			.andExpect(jsonPath("$.description").value("The switch has failed."))
			.andExpect(jsonPath("$.severity").value("CRITICAL"))
			.andExpect(jsonPath("$.major").value(true))
			.andExpect(jsonPath("$.locations[*].code", contains("KAN", "POL")))
			.andExpect(jsonPath("$.asset.assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.status").value("OPEN"))
			.andExpect(jsonPath("$.version").value(1));
		asOfficer(get(url + "/timeline")).andExpect(jsonPath("$.content[*].type", contains("RECORDED", "DETAILS_CHANGED")))
			.andExpect(jsonPath("$.content[1].note")
				.value("Title: Network down at Polonnaruwa → Network and phones down at Polonnaruwa; Description changed;"
						+ " Category: Network → Server; Severity: High → Critical; Major incident: no → yes;"
						+ " Asset: (none) → AST-0001;"
						+ " Affected locations: added Kandy District Office; removed Head Office"));

		// Working from an older copy is refused.
		asOfficer(put(url).content(correction("Too late", null, 0))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("incident.stale-version"));
		// The affected locations are part of what an incident says: changing only them moves
		// the version on too.
		asOfficer(put(url).content("""
				{"title": "Network and phones down at Polonnaruwa", "description": "The switch has failed.",
				 "category": "SERVER", "severity": "CRITICAL", "major": true, "startedAt": "%s",
				 "locationIds": [], "assetId": "%s", "version": 1}
				""".formatted(TWO_HOURS_AGO, switchAtFault)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.locations", hasSize(0)))
			.andExpect(jsonPath("$.version").value(2));
		asOfficer(get(url)).andExpect(jsonPath("$.version").value(2)).andExpect(jsonPath("$.locations", hasSize(0)));
		asOfficer(get(url + "/timeline?sort=occurredAt,desc&size=1")).andExpect(jsonPath("$.content[0].note")
			.value("Affected locations: removed Kandy District Office, Polonnaruwa Rehabilitation Centre"));
		// A location taken off can be put back.
		asOfficer(put(url).content(correction("Network and phones down at Polonnaruwa", locations(kandy), 2)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.locations[*].code", contains("KAN")))
			.andExpect(jsonPath("$.asset").doesNotExist());
		asOfficer(get(incidents()).param("locationId", this.polonnaruwa)).andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(incidents()).param("locationId", kandy)).andExpect(jsonPath("$.content", hasSize(1)));
	}

	@Test
	void aCorrectionIsHeldToTheSameRulesAsANewIncident() throws Exception {
		String url = recorded("Network down at Polonnaruwa", locations(this.polonnaruwa));
		String closedLocation = location(this.a, "OLD", "Closed centre");
		String stays = recorded("At a centre that later closed", locations(closedLocation));
		asAdminOf(this.a, post(base(this.a) + "/locations/" + closedLocation + "/deactivate"))
			.andExpect(status().isOk());

		asOfficer(put(url).content("{\"title\": \"x\", \"description\": \"x\", \"category\": \"NETWORK\","
				+ " \"severity\": \"HIGH\", \"major\": false, \"version\": 0}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(put(url).content("{\"title\": \"x\", \"description\": \"x\", \"category\": \"NETWORK\","
				+ " \"severity\": \"HIGH\", \"major\": false, \"startedAt\": \"%s\"}".formatted(TWO_HOURS_AGO)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(put(url).content("{\"title\": \"x\", \"description\": \"x\", \"category\": \"NETWORK\","
				+ " \"severity\": \"HIGH\", \"major\": false, \"startedAt\": \"%s\", \"version\": 0}"
					.formatted(NOW.plusSeconds(3600))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("incident.time-in-future"));
		asOfficer(put(url).content(correction("x", locations(closedLocation), 0))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("location.inactive"));
		asOfficer(put(url).content(correction("x", locations(UUID.randomUUID().toString()), 0)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("location.not-found"));
		asOfficer(put(url).content(correction("x", "\"assetId\": \"" + UUID.randomUUID() + "\"", 0)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		asOfficer(put(incidents() + "/" + UUID.randomUUID()).content(correction("x", null, 0)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("incident.not-found"));
		asOfficer(get(url)).andExpect(jsonPath("$.title").value("Network down at Polonnaruwa"))
			.andExpect(jsonPath("$.version").value(0));

		// A location that has gone out of use since stays on the incidents that already name it.
		asOfficer(put(stays).content(correction("Corrected", locations(closedLocation), 0))).andExpect(status().isOk())
			.andExpect(jsonPath("$.title").value("Corrected"))
			.andExpect(jsonPath("$.locations[*].code", contains("OLD")));
	}

	// --- who may do what ---------------------------------------------------------------------

	@Test
	void onlyItStaffAndTheAdministratorSeeIncidentsInFullAndHandleThem() throws Exception {
		JoinedMember staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember manager = TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER");
		JoinedMember storeKeeper = TestInstitutions.join(this.mockMvc, this.a, "ASSET_MANAGER");
		String url = recorded("Network down at Polonnaruwa", null);
		String caseId = id(as(staff.session(), post(base(this.a) + "/cases").content("""
				{"type": "SERVICE_REQUEST", "category": "NETWORK", "title": "No internet", "description": "Please help."}
				""")));

		for (MockHttpSession outsider : new MockHttpSession[] { staff.session(), manager.session(),
				storeKeeper.session() }) {
			as(outsider, get(incidents())).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("auth.forbidden"));
			as(outsider, get(url)).andExpect(status().isForbidden());
			as(outsider, get(url + "/timeline")).andExpect(status().isForbidden());
			as(outsider, get(url + "/cases")).andExpect(status().isForbidden());
			as(outsider, post(incidents()).content(incident("Planted", null))).andExpect(status().isForbidden());
			as(outsider, put(url).content(correction("Changed", null, 0))).andExpect(status().isForbidden());
			as(outsider, post(url + "/status").content("{\"status\": \"INVESTIGATING\"}"))
				.andExpect(status().isForbidden());
			as(outsider, put(url + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(staff.membershipId())))
				.andExpect(status().isForbidden());
			as(outsider, post(url + "/updates").content("{\"text\": \"Me too\"}")).andExpect(status().isForbidden());
			as(outsider, post(url + "/withdraw").content("{\"reason\": \"Mine\"}")).andExpect(status().isForbidden());
			as(outsider, put(url + "/cases/" + caseId)).andExpect(status().isForbidden());
			// What every member does see.
			as(outsider, get(incidents() + "/current")).andExpect(status().isOk())
				.andExpect(jsonPath("$[*].title", contains("Network down at Polonnaruwa")));
		}
		this.mockMvc.perform(get(incidents())).andExpect(status().isUnauthorized());
		this.mockMvc.perform(get(incidents() + "/current")).andExpect(status().isUnauthorized());
		// The platform administrator has no way into an institution's incidents either.
		as(TestSessions.signInAsAdmin(this.mockMvc), get(incidents() + "/current")).andExpect(status().isForbidden());

		// The institution's administrator handles incidents like IT staff.
		asAdminOf(this.a, post(url + "/updates").content("{\"text\": \"The supplier has been called.\"}"))
			.andExpect(status().isCreated());
		asAdminOf(this.a, get(url)).andExpect(jsonPath("$.status").value("OPEN"));
		asOfficer(get(url)).andExpect(jsonPath("$.title").value("Network down at Polonnaruwa"))
			.andExpect(jsonPath("$.caseCount").value(0));
		as(this.officer.session(), get(base(this.a) + "/membership")).andExpect(jsonPath("$.permissions",
				hasItems("institution.incident.view", "institution.incident.manage", "institution.incident.view-current")));
	}

	// --- keeping institutions apart ----------------------------------------------------------

	@Test
	void anotherInstitutionSeesAndTouchesNoneOfIt() throws Exception {
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		String officeOfB = location(this.b, "HO", "B's office");
		String switchOfA = asset("Cisco Catalyst 2960 switch");
		String url = recorded("Network down at Polonnaruwa", locations(this.polonnaruwa));
		String id = url.substring(url.lastIndexOf('/') + 1);
		String inB = base(this.b) + "/incidents";

		// A's addresses do not exist for B's officer.
		as(officerOfB.session(), get(incidents())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(officerOfB.session(), get(incidents() + "/current")).andExpect(status().isNotFound());
		as(officerOfB.session(), get(url)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(officerOfB.session(), post(url + "/withdraw").content("{\"reason\": \"Mine\"}"))
			.andExpect(status().isNotFound());
		// Under B's own address, A's incident is not there either.
		as(officerOfB.session(), get(inB + "/" + id)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("incident.not-found"));
		as(officerOfB.session(), get(inB + "/" + id + "/timeline")).andExpect(status().isNotFound());
		as(officerOfB.session(), put(inB + "/" + id).content(correction("Taken over", null, 0)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("incident.not-found"));
		as(officerOfB.session(), post(inB + "/" + id + "/status").content("{\"status\": \"INVESTIGATING\"}"))
			.andExpect(status().isNotFound());
		as(officerOfB.session(), post(inB + "/" + id + "/updates").content("{\"text\": \"Hello\"}"))
			.andExpect(status().isNotFound());
		// B cannot say its incidents affect A's locations, involve A's assets or belong to A's people.
		as(officerOfB.session(), post(inB).content(incident("B's trouble", locations(this.polonnaruwa))))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("location.not-found"));
		as(officerOfB.session(), post(inB).content(incident("B's trouble", "\"assetId\": \"" + switchOfA + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		String ofB = inB + "/" + id(as(officerOfB.session(), post(inB).content(incident("B's trouble", locations(officeOfB)))));
		as(officerOfB.session(),
				put(ofB + "/assignee").content("{\"membershipId\": \"%s\"}".formatted(this.officer.membershipId())))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("membership.not-found"));
		as(officerOfB.session(), get(inB)).andExpect(jsonPath("$.content[*].title", contains("B's trouble")));
		as(officerOfB.session(), get(inB).param("locationId", this.polonnaruwa))
			.andExpect(jsonPath("$.content", hasSize(0)));
		as(officerOfB.session(), get(inB + "/current")).andExpect(jsonPath("$[*].title", contains("B's trouble")));

		// And the database agrees, whatever the application is asked.
		for (String table : new String[] { "incident", "incident_location", "incident_activity", "incident_number" }) {
			Long seenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
					() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Long.class));
			Long seenByA = TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Long.class));
			Assertions.assertThat(seenByB).as("B's rows in %s", table).isEqualTo(1);
			Assertions.assertThat(seenByA).as("A's rows in %s", table).isEqualTo(1);
		}
		Integer changedByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.update("UPDATE incident SET title = 'Rewritten' WHERE id = ?", UUID.fromString(id)));
		Assertions.assertThat(changedByB).isZero();
		asOfficer(get(url)).andExpect(jsonPath("$.title").value("Network down at Polonnaruwa"));
		asOfficer(get(incidents())).andExpect(jsonPath("$.content[*].title", containsInAnyOrder("Network down at Polonnaruwa")));
	}

	/** The rules of an incident hold even for SQL that skips the application. */
	@Test
	void theDatabaseHoldsTheRulesOfAnIncidentItself() throws Exception {
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		String officeOfB = location(this.b, "HO", "B's office");
		UUID assetOfB = UUID.fromString(id(as(officerOfB.session(), post(base(this.b) + "/assets").content("""
				{"category": "SERVER", "description": "B's server", "locationId": "%s"}
				""".formatted(officeOfB)))));
		String url = recorded("Network down at Polonnaruwa", locations(this.polonnaruwa));
		UUID incident = UUID.fromString(url.substring(url.lastIndexOf('/') + 1));
		String resolvedUrl = recorded("Already put right", null);
		asOfficer(post(resolvedUrl + "/status").content("{\"status\": \"RESOLVED\", \"resolution\": \"Restarted.\"}"))
			.andExpect(status().isOk());
		UUID resolved = UUID.fromString(resolvedUrl.substring(resolvedUrl.lastIndexOf('/') + 1));
		UUID admin = TestData.adminId(this.jdbcTemplate);
		UUID recorder = this.officer.membershipId();

		refusedIn(this.a, "UPDATE incident SET status = 'ON_FIRE' WHERE id = ?", "ck_incident_status", incident);
		refusedIn(this.a, "UPDATE incident SET category = 'WEATHER' WHERE id = ?", "ck_incident_category", incident);
		refusedIn(this.a, "UPDATE incident SET severity = 'TERRIBLE' WHERE id = ?", "ck_incident_severity", incident);
		refusedIn(this.a, "UPDATE incident SET title = '  ' WHERE id = ?", "ck_incident_title", incident);
		refusedIn(this.a, "UPDATE incident SET description = ' ' WHERE id = ?", "ck_incident_description", incident);
		// Nothing works again before it stopped working.
		refusedIn(this.a, "UPDATE incident SET restored_at = started_at - interval '1 second' WHERE id = ?",
				"ck_incident_restored", resolved);
		// An incident that is over says when things worked again and what put it right; one that
		// is still being looked into says neither.
		refusedIn(this.a, "UPDATE incident SET status = 'RESOLVED' WHERE id = ?", "ck_incident_resolved", incident);
		refusedIn(this.a, "UPDATE incident SET status = 'CLOSED', restored_at = now() WHERE id = ?",
				"ck_incident_resolved", incident);
		refusedIn(this.a, "UPDATE incident SET restored_at = now() WHERE id = ?", "ck_incident_resolved", incident);
		refusedIn(this.a, "UPDATE incident SET resolution = 'Fixed' WHERE id = ?", "ck_incident_resolved", incident);
		refusedIn(this.a, "UPDATE incident SET status = 'MITIGATED' WHERE id = ?", "ck_incident_resolved", incident);
		refusedIn(this.a, "UPDATE incident SET resolution = NULL WHERE id = ?", "ck_incident_resolved", resolved);
		refusedIn(this.a, "UPDATE incident SET resolution = '  ' WHERE id = ?", "ck_incident_resolved", resolved);
		// Exactly the withdrawn incidents give a reason.
		refusedIn(this.a, "UPDATE incident SET status = 'WITHDRAWN' WHERE id = ?", "ck_incident_withdrawn_reason",
				incident);
		refusedIn(this.a, "UPDATE incident SET withdrawn_reason = 'A mistake' WHERE id = ?",
				"ck_incident_withdrawn_reason", incident);
		// An incident of A cannot name an asset or a member of B.
		refusedIn(this.a, "UPDATE incident SET asset_id = ? WHERE id = ?", "fk_incident_asset", assetOfB, incident);
		refusedIn(this.a, "UPDATE incident SET assigned_to = ? WHERE id = ?", "fk_incident_assigned_to",
				officerOfB.membershipId(), incident);
		// One number, one incident.
		refusedIn(this.a, "UPDATE incident SET incident_number = (SELECT incident_number FROM incident WHERE id = ?)"
				+ " WHERE id = ?", "uq_incident_number", resolved, incident);
		// A location is on an incident once at a time, and only a location of its own institution.
		String affects = """
				INSERT INTO incident_location (institution_id, incident_id, location_id, added_by, created_by, updated_by)
				VALUES (?, ?, ?, ?, ?, ?)
				""";
		refusedIn(this.a, affects, "uq_incident_location_current", this.a.id(), incident,
				UUID.fromString(this.polonnaruwa), recorder, admin, admin);
		refusedIn(this.a, affects, "fk_incident_location_location", this.a.id(), incident, UUID.fromString(officeOfB),
				recorder, admin, admin);
		refusedIn(this.b, affects, "row-level security", this.a.id(), incident, UUID.fromString(this.polonnaruwa),
				officerOfB.membershipId(), admin, admin);
		refusedIn(this.a, "UPDATE incident_location SET removed_at = now() WHERE incident_id = ?",
				"ck_incident_location_removed", incident);
		// The timeline can be added to but never rewritten, and nothing can be erased.
		refusedIn(this.a,
				"INSERT INTO incident_activity (institution_id, incident_id, activity_type, actor) VALUES (?, ?, 'GOSSIP', ?)",
				"ck_incident_activity_type", this.a.id(), incident, recorder);
		for (String attempt : new String[] { "UPDATE incident_activity SET note = 'rewritten'",
				"DELETE FROM incident_activity", "DELETE FROM incident_location", "DELETE FROM incident",
				"DELETE FROM incident_number" }) {
			refusedIn(this.a, attempt, "permission denied");
		}
		// Said properly, it is accepted: the rules are not simply refusing everything.
		Assertions
			.assertThat(TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> this.jdbcTemplate
				.update("UPDATE incident SET status = 'MITIGATED', restored_at = started_at WHERE id = ?", incident)))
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
