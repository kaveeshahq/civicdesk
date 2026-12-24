package com.civicdesk.procurement;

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
 * What the tests of a request's way after handing in share: two institutions, two departments,
 * the people who play a part, and the steps that take a request to each stage.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
abstract class ProcurementProgressScenario {

	static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Colombo"));

	static final String ONE_ITEM = """
			[{"description": "A4 laser printer, duplex, network", "quantity": 1, "estimatedUnitPrice": 85000}]""";

	@Autowired
	MockMvc mockMvc;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	TransactionTemplate transactionTemplate;

	Institution a;

	Institution b;

	String administration;

	/** A department with nobody in it who could approve for it. */
	String finance;

	JoinedMember officer;

	/** A Department Manager placed in Administration. */
	JoinedMember manager;

	@BeforeEach
	void twoInstitutionsTwoDepartmentsAnItOfficerAndADepartmentManager() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.administration = department(this.a, "ADM", "Administration");
		this.finance = department(this.a, "FIN", "Finance Division");
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		this.manager = join(this.a, "Chandra Bandara", "DEPARTMENT_MANAGER", this.administration);
	}

	static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	String requests() {
		return base(this.a) + "/procurement-requests";
	}

	ResultActions as(MockHttpSession session, MockHttpServletRequestBuilder request) throws Exception {
		return this.mockMvc.perform(request.session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	ResultActions asOfficer(MockHttpServletRequestBuilder request) throws Exception {
		return as(this.officer.session(), request);
	}

	ResultActions asManager(MockHttpServletRequestBuilder request) throws Exception {
		return as(this.manager.session(), request);
	}

	/** As the administrator of the first institution. */
	ResultActions asAdmin(MockHttpServletRequestBuilder request) throws Exception {
		return as(admin(), request);
	}

	MockHttpSession admin() {
		return this.a.administrator().session();
	}

	/** The membership of the first institution's administrator. */
	UUID adminMembership() throws Exception {
		return membershipOf(this.a);
	}

	/** The membership of an institution's administrator. */
	UUID membershipOf(Institution institution) throws Exception {
		return UUID.fromString(JsonPath.read(this.mockMvc
			.perform(get(base(institution) + "/membership").session(institution.administrator().session()))
			.andReturn()
			.getResponse()
			.getContentAsString(), "$.membershipId"));
	}

	static String id(ResultActions created) throws Exception {
		return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
				"$.id");
	}

	static String idOf(String url) {
		return url.substring(url.lastIndexOf('/') + 1);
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

	String reportedCase(String title) throws Exception {
		return id(asOfficer(post(base(this.a) + "/cases").content("""
				{"type": "EQUIPMENT_REPAIR", "category": "PRINTER", "title": "%s", "description": "Please help."}
				""".formatted(title))));
	}

	/** A draft written by the given member, as a URL. */
	String drafted(MockHttpSession session, String title, String departmentId, String items, String extra)
			throws Exception {
		return requests() + "/" + id(as(session, post(requests()).content(
				("{\"kind\": \"EQUIPMENT\", \"title\": \"%s\", \"justification\": \"The old one failed.\"%s,"
						+ " \"items\": %s%s}")
					.formatted(title, (departmentId != null) ? ", \"departmentId\": \"" + departmentId + "\"" : "",
							items, (extra != null) ? ", " + extra : ""))));
	}

	/** A quotation on the request, as a URL. */
	String quoted(MockHttpSession session, String request, String supplier, String amount, String extra)
			throws Exception {
		return request + "/quotations/" + id(as(session, post(request + "/quotations").content("""
				{"supplier": "%s", "quotedOn": "%s", "amount": %s%s}
				""".formatted(supplier, TODAY.minusDays(3), amount, (extra != null) ? ", " + extra : ""))));
	}

	ResultActions recommend(MockHttpSession session, String quotation, String reason) throws Exception {
		return as(session, put(quotation + "/recommendation")
			.content((reason != null) ? "{\"reason\": \"" + reason + "\"}" : "{}"));
	}

	ResultActions move(MockHttpSession session, String url, String status, String note) throws Exception {
		return as(session, post(url + "/status").content("{\"status\": \"%s\"%s}".formatted(status,
				(note != null) ? ", \"note\": \"" + note + "\"" : "")));
	}

	ResultActions approve(MockHttpSession session, String url, String note) throws Exception {
		return as(session, post(url + "/approve").content((note != null) ? "{\"note\": \"" + note + "\"}" : "{}"));
	}

	ResultActions reject(MockHttpSession session, String url, String reason) throws Exception {
		return as(session,
				post(url + "/reject").content((reason != null) ? "{\"reason\": \"" + reason + "\"}" : "{}"));
	}

	ResultActions order(MockHttpSession session, String url, String reference, LocalDate orderedOn,
			LocalDate expectedOn) throws Exception {
		return as(session, post(url + "/order").content("""
				{"orderReference": %s, "orderedOn": %s, "expectedOn": %s}
				""".formatted(quote(reference), quote(orderedOn), quote(expectedOn))));
	}

	ResultActions receive(MockHttpSession session, String url, LocalDate receivedOn, String reference)
			throws Exception {
		return as(session, post(url + "/receipt").content("""
				{"receivedOn": %s, "reference": %s}
				""".formatted(quote(receivedOn), quote(reference))));
	}

	private static String quote(Object value) {
		return (value != null) ? "\"" + value + "\"" : "null";
	}

	/**
	 * A request by the IT officer for Administration with one item and one recommended
	 * quotation from Lanka Computers for Rs 82,000, handed in and waiting for the department.
	 */
	String handedIn(String title) throws Exception {
		return handedIn(title, null);
	}

	String handedIn(String title, String extra) throws Exception {
		String url = drafted(this.officer.session(), title, this.administration, ONE_ITEM, extra);
		recommend(this.officer.session(), quoted(this.officer.session(), url, "Lanka Computers", "82000", null), null)
			.andExpect(status().isOk());
		move(this.officer.session(), url, "SUBMITTED", null).andExpect(status().isOk());
		return url;
	}

	/** As {@link #handedIn}, approved by the department's manager and then by the administrator. */
	String approved(String title) throws Exception {
		return approved(title, null);
	}

	String approved(String title, String extra) throws Exception {
		String url = handedIn(title, extra);
		approve(this.manager.session(), url, null).andExpect(status().isOk());
		approve(admin(), url, null).andExpect(status().isOk());
		return url;
	}

	/** As {@link #approved}, ordered three days ago under the given reference. */
	String ordered(String title, String reference) throws Exception {
		String url = approved(title);
		order(this.officer.session(), url, reference, TODAY.minusDays(3), null).andExpect(status().isOk());
		return url;
	}

	/** As {@link #ordered}, arrived yesterday. */
	String received(String title, String reference) throws Exception {
		String url = ordered(title, reference);
		receive(this.officer.session(), url, TODAY.minusDays(1), null).andExpect(status().isOk());
		return url;
	}

	void refusedIn(Institution institution, String sql, String expected, Object... arguments) {
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, institution.id(),
					() -> this.jdbcTemplate.update(sql, arguments)))
			.as(sql)
			.rootCause()
			.hasMessageContaining(expected);
	}

}
