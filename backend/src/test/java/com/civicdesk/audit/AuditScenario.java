package com.civicdesk.audit;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.civicdesk.PostgresTestDatabase;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What the tests of the audit log share: two institutions, and in the first a department, a
 * location and one of each kind of person. Everything the log should tell of is done through
 * the real requests, and the log is then read the way its reader would read it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
abstract class AuditScenario {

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

	String headOffice;

	/** An IT Officer, placed nowhere. */
	JoinedMember officer;

	/** Ordinary staff placed in Administration. */
	JoinedMember staff;

	/** The membership of the first institution's administrator. */
	UUID admin;

	@BeforeEach
	void twoInstitutionsAndTheirPeople() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.administration = department(this.a, "ADM", "Administration");
		this.headOffice = location(this.a, "HO", "Head Office");
		this.officer = join(this.a, "Nimal Silva", "IT_OFFICER", null);
		this.staff = join(this.a, "Sunil Fernando", "STAFF", this.administration);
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

	MockHttpSession platformAdministrator() throws Exception {
		return TestSessions.signInAsAdmin(this.mockMvc);
	}

	/** The id of what a request made, whether it answers 200 or 201. */
	static String id(ResultActions made) throws Exception {
		return JsonPath.read(made.andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString(),
				"$.id");
	}

	// --- the log -----------------------------------------------------------------------------

	/**
	 * The first institution's audit log as its administrator reads it, oldest first so that a
	 * test can follow what was done in the order it was done. Up to 200 lines.
	 * @param query what to narrow it to, such as {@code area=CASE&actor=...}; may be empty
	 */
	ResultActions log(String query) throws Exception {
		return asAdmin(get(in("/audit-log?size=200&sort=occurredAt,asc" + (query.isEmpty() ? "" : "&" + query))))
			.andExpect(status().isOk());
	}

	/** One thing from each line the query finds, oldest first: {@code action}, {@code summary}. */
	List<String> logged(String query, String field) throws Exception {
		return JsonPath.read(log(query).andReturn().getResponse().getContentAsString(), "$.content[*]." + field);
	}

	long linesInLog() throws Exception {
		Number total = JsonPath.read(log("").andReturn().getResponse().getContentAsString(), "$.page.totalElements");
		return total.longValue();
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

	// --- records -----------------------------------------------------------------------------

	/** A service request by the member of staff. */
	String reported(String title) throws Exception {
		return id(as(this.staff, post(in("/cases")).content("""
				{"type": "SERVICE_REQUEST", "category": "SOFTWARE", "title": "%s", "description": "Please help."}
				""".formatted(title))));
	}

	void move(MockHttpSession session, String caseId, String status, String more) throws Exception {
		as(session, post(in("/cases/" + caseId + "/status"))
			.content("{\"status\": \"%s\"%s}".formatted(status, (more != null) ? ", " + more : "")))
			.andExpect(status().isOk());
	}

	static String quoted(String value) {
		return (value != null) ? "\"" + value + "\"" : "null";
	}

}
