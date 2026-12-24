package com.civicdesk.reporting;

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
import org.junit.jupiter.api.BeforeEach;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What the tests of reports share: two institutions, and in the first two departments, two
 * locations and one of each kind of person. Everything a report counts is made through the
 * real requests, the way the people themselves would make it; only time is moved by hand,
 * because nobody can wait a month for a test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
abstract class ReportScenario {

	static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Colombo"));

	@Autowired
	MockMvc mockMvc;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	TransactionTemplate transactionTemplate;

	Institution a;

	Institution b;

	String administration;

	String finance;

	String headOffice;

	String galle;

	/** An IT Officer, placed nowhere. */
	JoinedMember officer;

	/** A Department Manager placed in Administration. */
	JoinedMember manager;

	/** Ordinary staff placed in Administration. */
	JoinedMember staff;

	/** An Asset Manager, placed nowhere. */
	JoinedMember keeper;

	/** The membership of the first institution's administrator. */
	UUID admin;

	@BeforeEach
	void twoInstitutionsAndTheirPeople() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.administration = department(this.a, "ADM", "Administration");
		this.finance = department(this.a, "FIN", "Finance Division");
		this.headOffice = location(this.a, "HO", "Head Office");
		this.galle = location(this.a, "GAL", "Galle Centre");
		this.officer = join(this.a, "Nimal Silva", "IT_OFFICER", null);
		this.manager = join(this.a, "Chandra Bandara", "DEPARTMENT_MANAGER", this.administration);
		this.staff = join(this.a, "Sunil Fernando", "STAFF", this.administration);
		this.keeper = join(this.a, "Padma Wijesinghe", "ASSET_MANAGER", null);
		this.admin = membershipOf(this.a);
	}

	// --- requests ----------------------------------------------------------------------------

	static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	String in(String path) {
		return base(this.a) + path;
	}

	ResultActions as(MockHttpSession session, MockHttpServletRequestBuilder request) throws Exception {
		return this.mockMvc.perform(request.session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	ResultActions as(JoinedMember member, MockHttpServletRequestBuilder request) throws Exception {
		return as(member.session(), request);
	}

	ResultActions asAdmin(MockHttpServletRequestBuilder request) throws Exception {
		return as(adminSession(), request);
	}

	MockHttpSession adminSession() {
		return this.a.administrator().session();
	}

	/** A report of the first institution, as the given person. */
	ResultActions report(JoinedMember reader, String report) throws Exception {
		return as(reader, get(in("/reports/" + report)));
	}

	ResultActions report(MockHttpSession reader, String report) throws Exception {
		return as(reader, get(in("/reports/" + report)));
	}

	MockHttpSession platformAdministrator() throws Exception {
		return TestSessions.signInAsAdmin(this.mockMvc);
	}

	/** The id of what a request made, whether it answers 200 or 201. */
	static String id(ResultActions made) throws Exception {
		return JsonPath.read(made.andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString(),
				"$.id");
	}

	// --- people and places -------------------------------------------------------------------

	UUID membershipOf(Institution institution) throws Exception {
		return UUID.fromString(JsonPath.read(this.mockMvc
			.perform(get(base(institution) + "/membership").session(institution.administrator().session()))
			.andReturn()
			.getResponse()
			.getContentAsString(), "$.membershipId"));
	}

	String department(Institution institution, String code, String name) throws Exception {
		return id(as(institution.administrator().session(), post(base(institution) + "/departments")
			.content("{\"code\": \"%s\", \"name\": \"%s\"}".formatted(code, name))));
	}

	String location(Institution institution, String code, String name) throws Exception {
		return id(as(institution.administrator().session(), post(base(institution) + "/locations")
			.content("{\"code\": \"%s\", \"name\": \"%s\", \"type\": \"CENTRE\"}".formatted(code, name))));
	}

	JoinedMember join(Institution institution, String name, String role, String departmentId) throws Exception {
		String email = TestInstitutions.uniqueEmail();
		String invited = as(institution.administrator().session(),
				post(base(institution) + "/members/invitations").content("""
						{"email": "%s", "displayName": "%s", "roles": ["%s"], "departmentId": %s, "locationId": null}
						""".formatted(email, name, role, quoted(departmentId))))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		TestInstitutions.accept(this.mockMvc, JsonPath.read(invited, "$.token"), TestInstitutions.MEMBER_PASSWORD)
			.andExpect(status().isOk());
		return new JoinedMember(UUID.fromString(JsonPath.read(invited, "$.membershipId")), email,
				TestSessions.signIn(this.mockMvc, email, TestInstitutions.MEMBER_PASSWORD));
	}

	// --- cases -------------------------------------------------------------------------------

	/** Reports a case; its department and location are the reporter's own unless given. */
	String reported(MockHttpSession session, String type, String category, String departmentId, String locationId)
			throws Exception {
		return id(as(session, post(in("/cases")).content("""
				{"type": "%s", "category": "%s", "title": "Something is wrong", "description": "Please help.",
				 "departmentId": %s, "locationId": %s}
				""".formatted(type, category, quoted(departmentId), quoted(locationId)))));
	}

	/** A service request by the member of staff, so for Administration and at no location. */
	String request(String category) throws Exception {
		return reported(this.staff.session(), "SERVICE_REQUEST", category, null, null);
	}

	/** An equipment repair by the member of staff, so for Administration and at no location. */
	String repair(String category) throws Exception {
		return reported(this.staff.session(), "EQUIPMENT_REPAIR", category, null, null);
	}

	/** An equipment repair that names an asset, written down by the IT Officer. */
	String repairOf(String assetId, String category) throws Exception {
		return id(as(this.officer, post(in("/cases")).content("""
				{"type": "EQUIPMENT_REPAIR", "category": "%s", "title": "It broke", "description": "Please help.",
				 "assetId": "%s"}
				""".formatted(category, assetId))));
	}

	void move(MockHttpSession session, String caseId, String status, String more) throws Exception {
		as(session, post(in("/cases/" + caseId + "/status"))
			.content("{\"status\": \"%s\"%s}".formatted(status, (more != null) ? ", " + more : "")))
			.andExpect(status().isOk());
	}

	void assign(String caseId, UUID membershipId) throws Exception {
		asAdmin(put(in("/cases/" + caseId + "/assignee")).content("{\"membershipId\": \"" + membershipId + "\"}"))
			.andExpect(status().isOk());
	}

	/** Takes a service request to its end, as the IT Officer. */
	void closeRequest(String caseId) throws Exception {
		move(this.officer.session(), caseId, "IN_PROGRESS", null);
		move(this.officer.session(), caseId, "RESOLVED", "\"resolution\": \"Fixed.\"");
		move(this.officer.session(), caseId, "CLOSED", null);
	}

	/** Takes a repair that never left the building to its end, as the IT Officer. */
	void closeRepair(String caseId) throws Exception {
		move(this.officer.session(), caseId, "UNDER_INSPECTION", null);
		move(this.officer.session(), caseId, "CLOSED", "\"resolution\": \"Cleaned the rollers.\"");
	}

	void cancel(String caseId) throws Exception {
		move(this.officer.session(), caseId, "CANCELLED", "\"note\": \"Reported twice.\"");
	}

	/** Makes a case, and its closing if it was closed, so many days older than it is. */
	void age(String caseId, int reportedDaysAgo, int closedDaysAgo) {
		TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> this.jdbcTemplate.update("""
				UPDATE service_case
				   SET created_at = created_at - make_interval(days => ?),
				       closed_at = closed_at - make_interval(days => ?)
				 WHERE id = ?
				""", reportedDaysAgo, closedDaysAgo, UUID.fromString(caseId)));
	}

	/** Makes a case so many days older; when it was closed stays as it is. */
	void age(String caseId, int reportedDaysAgo) {
		age(caseId, reportedDaysAgo, 0);
	}

	// --- assets ------------------------------------------------------------------------------

	/** Enters an asset in the register, as the Asset Manager. Cost and warranty may be left out. */
	String asset(String category, String locationId, String cost, LocalDate warrantyUntil) throws Exception {
		return id(as(this.keeper, post(in("/assets")).content("""
				{"category": "%s", "description": "A %s", "locationId": "%s", "purchaseCost": %s, "warrantyUntil": %s}
				""".formatted(category, category.toLowerCase(), locationId, (cost != null) ? cost : "null",
				quoted((warrantyUntil != null) ? warrantyUntil.toString() : null)))));
	}

	void giveToDepartment(String assetId, String departmentId) throws Exception {
		as(this.keeper, put(in("/assets/" + assetId + "/assignment"))
			.content("{\"departmentId\": \"" + departmentId + "\"}"))
			.andExpect(status().isOk());
	}

	/** Writes down a piece of maintenance work, as the Asset Manager; answers the record's id. */
	String maintained(String assetId, String kind, LocalDate on, String cost) throws Exception {
		return id(as(this.keeper, post(in("/assets/" + assetId + "/maintenance")).content("""
				{"performedOn": "%s", "kind": "%s", "description": "Work was done.", "performedBy": "Lanka Computers",
				 "cost": %s}
				""".formatted(on, kind, (cost != null) ? cost : "null"))));
	}

	static String quoted(String value) {
		return (value != null) ? "\"" + value + "\"" : "null";
	}

}
