package com.civicdesk.notification;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What the tests of notifications share: two institutions, two departments, a location, and
 * one of each kind of person in the first institution. Everything is done through the real
 * requests, the way the people themselves would do it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
abstract class NotificationScenario {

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

	/** An IT Officer, placed nowhere. */
	JoinedMember officer;

	/** A Department Manager placed in Administration. */
	JoinedMember manager;

	/** Ordinary staff placed in Administration. */
	JoinedMember staff;

	/** The membership of the first institution's administrator. */
	UUID admin;

	@BeforeEach
	void twoInstitutionsAndTheirPeople() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.administration = department(this.a, "ADM", "Administration");
		this.finance = department(this.a, "FIN", "Finance Division");
		this.headOffice = location(this.a);
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		this.manager = join(this.a, "Chandra Bandara", "DEPARTMENT_MANAGER", this.administration);
		this.staff = join(this.a, "Sunil Fernando", "STAFF", this.administration);
		this.admin = membershipOf(this.a);
	}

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

	/** As the administrator of the first institution. */
	ResultActions asAdmin(MockHttpServletRequestBuilder request) throws Exception {
		return as(adminSession(), request);
	}

	MockHttpSession adminSession() {
		return this.a.administrator().session();
	}

	UUID membershipOf(Institution institution) throws Exception {
		return UUID.fromString(JsonPath.read(this.mockMvc
			.perform(get(base(institution) + "/membership").session(institution.administrator().session()))
			.andReturn()
			.getResponse()
			.getContentAsString(), "$.membershipId"));
	}

	/** The id of what a request made, whether it answers 200 or 201. */
	static String id(ResultActions made) throws Exception {
		return JsonPath.read(made.andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString(),
				"$.id");
	}

	String department(Institution institution, String code, String name) throws Exception {
		return id(as(institution.administrator().session(), post(base(institution) + "/departments")
			.content("{\"code\": \"%s\", \"name\": \"%s\"}".formatted(code, name))));
	}

	String location(Institution institution) throws Exception {
		return id(as(institution.administrator().session(), post(base(institution) + "/locations")
			.content("{\"code\": \"L%s\", \"name\": \"Location %s\", \"type\": \"CENTRE\"}"
				.formatted(UUID.randomUUID().toString().substring(0, 6).toUpperCase(), UUID.randomUUID()))));
	}

	JoinedMember join(Institution institution, String name, String role, String departmentId) throws Exception {
		String email = TestInstitutions.uniqueEmail();
		String invited = as(institution.administrator().session(),
				post(base(institution) + "/members/invitations").content("""
						{"email": "%s", "displayName": "%s", "roles": ["%s"], "departmentId": %s, "locationId": null}
						""".formatted(email, name, role, (departmentId != null) ? "\"" + departmentId + "\"" : "null")))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		TestInstitutions.accept(this.mockMvc, JsonPath.read(invited, "$.token"), TestInstitutions.MEMBER_PASSWORD)
			.andExpect(status().isOk());
		return new JoinedMember(UUID.fromString(JsonPath.read(invited, "$.membershipId")), email,
				TestSessions.signIn(this.mockMvc, email, TestInstitutions.MEMBER_PASSWORD));
	}

	/** A case reported by the given member, as a URL. */
	String reported(MockHttpSession session, String type, String title) throws Exception {
		return in("/cases/") + id(as(session, post(in("/cases")).content("""
				{"type": "%s", "category": "PRINTER", "title": "%s", "description": "Please help."}
				""".formatted(type, title))));
	}

	ResultActions move(MockHttpSession session, String url, String status, String more) throws Exception {
		return as(session, post(url + "/status")
			.content("{\"status\": \"%s\"%s}".formatted(status, (more != null) ? ", " + more : "")));
	}

	/** A procurement request with one quotation, recommended as the cheapest, still a draft; as a URL. */
	String drafted(MockHttpSession session, String title, String departmentId) throws Exception {
		String url = in("/procurement-requests/") + id(as(session, post(in("/procurement-requests")).content("""
				{"kind": "EQUIPMENT", "title": "%s", "justification": "The old one failed.", "departmentId": "%s",
				 "items": [{"description": "A4 laser printer", "quantity": 1, "estimatedUnitPrice": 25000}]}
				""".formatted(title, departmentId))));
		String quotation = id(as(session, post(url + "/quotations").content("""
				{"supplier": "Metro Office Systems", "quotedOn": "%s", "amount": 24500}
				""".formatted(TODAY))));
		as(session, put(url + "/quotations/" + quotation + "/recommendation").content("{}")).andExpect(status().isOk());
		return url;
	}

	// --- reading an inbox --------------------------------------------------------------------

	/** Somebody's whole inbox in the first institution, in the order things happened. */
	String inbox(MockHttpSession session) throws Exception {
		return inbox(this.a, session);
	}

	String inbox(Institution institution, MockHttpSession session) throws Exception {
		return this.mockMvc
			.perform(get(base(institution) + "/notifications?sort=occurredAt,asc&size=200").session(session))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
	}

	/** What somebody was told, in the order it happened. */
	List<String> kinds(MockHttpSession session) throws Exception {
		return JsonPath.read(inbox(session), "$.content[*].kind");
	}

	List<String> kinds(JoinedMember member) throws Exception {
		return kinds(member.session());
	}

	/** What somebody was told of the kinds that start with the given word, in the order it happened. */
	List<String> kinds(MockHttpSession session, String start) throws Exception {
		return kinds(session).stream().filter((kind) -> kind.startsWith(start)).toList();
	}

	List<String> kinds(JoinedMember member, String start) throws Exception {
		return kinds(member.session(), start);
	}

	/** The messages of somebody's notifications of one kind, in the order they came. */
	List<String> messages(MockHttpSession session, String kind) throws Exception {
		return JsonPath.read(inbox(session), "$.content[?(@.kind == '" + kind + "')].message");
	}

	/** One field of the latest notification somebody has. */
	<T> T latest(MockHttpSession session, String field) throws Exception {
		List<T> values = JsonPath.read(inbox(session), "$.content[*]." + field);
		return values.get(values.size() - 1);
	}

}
