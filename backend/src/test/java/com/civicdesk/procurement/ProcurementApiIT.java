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
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Procurement requests end to end: the application and its real database. Covers writing a
 * draft with its items, changing it, handing it in, sending it back and cancelling it, who sees
 * which requests and who may change them, what a case and an asset are told, and that one
 * institution's requests stay out of every other institution's reach.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class ProcurementApiIT {

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Colombo"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private Institution a;

	private Institution b;

	private String itDivision;

	private String finance;

	private JoinedMember officer;

	/** A Department Manager placed in the IT division. */
	private JoinedMember manager;

	@BeforeEach
	void twoInstitutionsTwoDepartmentsAnItOfficerAndADepartmentManager() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.itDivision = department(this.a, "IT", "IT Division");
		this.finance = department(this.a, "FIN", "Finance Division");
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		this.manager = join(this.a, "Chandra Bandara", "DEPARTMENT_MANAGER", this.itDivision);
	}

	private static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	private static String requests(Institution institution) {
		return base(institution) + "/procurement-requests";
	}

	private String requests() {
		return requests(this.a);
	}

	private ResultActions as(MockHttpSession session, MockHttpServletRequestBuilder request) throws Exception {
		return this.mockMvc.perform(request.session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	private ResultActions asOfficer(MockHttpServletRequestBuilder request) throws Exception {
		return as(this.officer.session(), request);
	}

	private ResultActions asManager(MockHttpServletRequestBuilder request) throws Exception {
		return as(this.manager.session(), request);
	}

	private ResultActions asAdminOf(Institution institution, MockHttpServletRequestBuilder request) throws Exception {
		return as(institution.administrator().session(), request);
	}

	private static String id(ResultActions created) throws Exception {
		return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
				"$.id");
	}

	private String department(Institution institution, String code, String name) throws Exception {
		return id(asAdminOf(institution, post(base(institution) + "/departments")
			.content("{\"code\": \"%s\", \"name\": \"%s\"}".formatted(code, name))));
	}

	private JoinedMember join(Institution institution, String name, String role, String departmentId)
			throws Exception {
		String email = TestInstitutions.uniqueEmail();
		String invited = asAdminOf(institution, post(base(institution) + "/members/invitations").content("""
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

	private String reportedCase(MockHttpSession session, Institution institution, String title) throws Exception {
		return id(as(session, post(base(institution) + "/cases").content("""
				{"type": "EQUIPMENT_REPAIR", "category": "NETWORK", "title": "%s", "description": "Please help."}
				""".formatted(title))));
	}

	private String asset(String description) throws Exception {
		String location = id(asAdminOf(this.a, post(base(this.a) + "/locations")
			.content("{\"code\": \"L%s\", \"name\": \"Location %s\", \"type\": \"CENTRE\"}"
				.formatted(UUID.randomUUID().toString().substring(0, 6).toUpperCase(), UUID.randomUUID()))));
		return id(asOfficer(post(base(this.a) + "/assets").content("""
				{"category": "NETWORK_DEVICE", "description": "%s", "locationId": "%s"}
				""".formatted(description, location))));
	}

	private static final String ONE_ITEM = """
			[{"description": "Power supply PWR-C2-640WAC", "quantity": 1, "estimatedUnitPrice": 12500}]""";

	/** The body of a request with the given title for the given department, plus whatever else is to be said. */
	private static String body(String title, String departmentId, String items, String extra) {
		return ("{\"kind\": \"EQUIPMENT\", \"title\": \"%s\", \"justification\": \"The old one failed.\"%s,"
				+ " \"items\": %s%s}")
			.formatted(title, (departmentId != null) ? ", \"departmentId\": \"" + departmentId + "\"" : "",
					(items != null) ? items : "[]", (extra != null) ? ", " + extra : "");
	}

	/** A draft by the IT officer for the IT division with one item, as a URL. */
	private String drafted(String title) throws Exception {
		return requests() + "/" + id(asOfficer(post(requests()).content(body(title, this.itDivision, ONE_ITEM, null))));
	}

	private ResultActions move(MockHttpSession session, String url, String status, String note) throws Exception {
		return as(session, post(url + "/status").content("{\"status\": \"%s\"%s}".formatted(status,
				(note != null) ? ", \"note\": \"" + note + "\"" : "")));
	}

	private ResultActions move(String url, String status, String note) throws Exception {
		return move(this.officer.session(), url, status, note);
	}

	private static String idOf(String url) {
		return url.substring(url.lastIndexOf('/') + 1);
	}

	// --- writing one ------------------------------------------------------------------------

	@Test
	void aRequestStartsAsADraftWithTheNextNumberItsItemsAndWhatItPointsAt() throws Exception {
		String caseId = reportedCase(this.officer.session(), this.a, "Core switch is dead");
		String theSwitch = asset("Cisco Catalyst 2960 switch");

		ResultActions created = asOfficer(post(requests()).content("""
				{"kind": "EQUIPMENT", "title": "  Replacement power supply  ",
				 "justification": "The power supply of the core switch failed and cannot be repaired.",
				 "departmentId": "%s", "neededBy": "%s", "caseId": "%s", "assetId": "%s",
				 "items": [{"description": "  Power supply PWR-C2-640WAC  ", "quantity": 2, "estimatedUnitPrice": 6250.50},
				           {"description": "Rack fan", "quantity": 3, "estimatedUnitPrice": 1500}]}
				""".formatted(this.itDivision, TODAY.plusDays(30), caseId, theSwitch)));

		String id = id(created);
		created.andExpect(header().string("Location", endsWith("/procurement-requests/" + id)))
			.andExpect(jsonPath("$.requestNumber", matchesPattern("PR-\\d{4}-0001")))
			.andExpect(jsonPath("$.status").value("DRAFT"))
			.andExpect(jsonPath("$.kind").value("EQUIPMENT"))
			.andExpect(jsonPath("$.title").value("Replacement power supply"))
			.andExpect(jsonPath("$.department.id").value(this.itDivision))
			.andExpect(jsonPath("$.department.name").value("IT Division"))
			.andExpect(jsonPath("$.neededBy").value(TODAY.plusDays(30).toString()))
			.andExpect(jsonPath("$.linkedCase.id").value(caseId))
			.andExpect(jsonPath("$.linkedCase.caseNumber", matchesPattern("IT-\\d{4}-0001")))
			.andExpect(jsonPath("$.asset.assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.requestedBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.items", hasSize(2)))
			.andExpect(jsonPath("$.items[0].lineNumber").value(1))
			.andExpect(jsonPath("$.items[0].description").value("Power supply PWR-C2-640WAC"))
			.andExpect(jsonPath("$.items[0].quantity").value(2))
			.andExpect(jsonPath("$.items[0].estimatedUnitPrice").value(6250.50))
			.andExpect(jsonPath("$.items[0].estimatedTotal").value(12501.00))
			.andExpect(jsonPath("$.items[1].lineNumber").value(2))
			.andExpect(jsonPath("$.items[1].estimatedTotal").value(4500.00))
			.andExpect(jsonPath("$.estimatedTotal").value(17001.00))
			.andExpect(jsonPath("$.quotationCount").value(0))
			.andExpect(jsonPath("$.recommendation").doesNotExist())
			.andExpect(jsonPath("$.submittedAt").doesNotExist())
			.andExpect(jsonPath("$.cancelledReason").doesNotExist())
			.andExpect(jsonPath("$.nextStatuses", contains("SUBMITTED", "CANCELLED")))
			.andExpect(jsonPath("$.version").value(0));

		String url = requests() + "/" + id;
		asOfficer(get(url)).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(2)));
		asOfficer(get(url + "/timeline")).andExpect(jsonPath("$.content[*].type", contains("RECORDED")))
			.andExpect(jsonPath("$.content[0].toStatus").value("DRAFT"))
			.andExpect(jsonPath("$.content[0].actor.membershipId").value(this.officer.membershipId().toString()));

		// The next one gets the next number, and needs no more than a kind, a title and a reason.
		asOfficer(post(requests()).content("""
				{"kind": "SOFTWARE", "title": "Antivirus licences", "justification": "They run out in March.",
				 "departmentId": "%s"}
				""".formatted(this.finance)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.requestNumber", matchesPattern("PR-\\d{4}-0002")))
			.andExpect(jsonPath("$.items", empty()))
			.andExpect(jsonPath("$.estimatedTotal").value(0.00))
			.andExpect(jsonPath("$.linkedCase").doesNotExist())
			.andExpect(jsonPath("$.asset").doesNotExist());
		// Each institution counts for itself.
		String ofB = department(this.b, "ADM", "Administration");
		asAdminOf(this.b, post(requests(this.b)).content(body("Their own", ofB, null, null)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.requestNumber", matchesPattern("PR-\\d{4}-0001")));
	}

	@Test
	void aRequestSaysWhatKindWhyForWhomAndItsItemsMakeSense() throws Exception {
		asOfficer(post(requests()).content("""
				{"title": "x", "justification": "x", "departmentId": "%s"}""".formatted(this.itDivision)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(post(requests()).content("""
				{"kind": "FURNITURE", "title": "x", "justification": "x", "departmentId": "%s"}"""
			.formatted(this.itDivision)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));
		asOfficer(post(requests()).content("""
				{"kind": "OTHER", "title": "x", "justification": " ", "departmentId": "%s"}"""
			.formatted(this.itDivision)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		for (String item : new String[] { "{\"description\": \"Fan\", \"quantity\": 0, \"estimatedUnitPrice\": 10}",
				"{\"description\": \"Fan\", \"quantity\": 1, \"estimatedUnitPrice\": -1}",
				"{\"description\": \"Fan\", \"quantity\": 1, \"estimatedUnitPrice\": 10.555}",
				"{\"description\": \" \", \"quantity\": 1, \"estimatedUnitPrice\": 10}",
				"{\"description\": \"Fan\", \"quantity\": 1}", "null" }) {
			asOfficer(post(requests()).content(body("x", this.itDivision, "[" + item + "]", null)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("validation.failed"));
		}
		asOfficer(post(requests()).content(body("x", this.itDivision, ONE_ITEM,
				"\"neededBy\": \"" + TODAY.minusDays(1) + "\"")))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.needed-by-in-past"));

		// The IT officer is placed in no department, so must say which one it is for.
		asOfficer(post(requests()).content(body("x", null, ONE_ITEM, null))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.department-required"));
		asOfficer(post(requests()).content(body("x", UUID.randomUUID().toString(), ONE_ITEM, null)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("department.not-found"));
		asOfficer(post(requests()).content(body("x", this.itDivision, ONE_ITEM,
				"\"caseId\": \"" + UUID.randomUUID() + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		asOfficer(post(requests()).content(body("x", this.itDivision, ONE_ITEM,
				"\"assetId\": \"" + UUID.randomUUID() + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		// Nothing was written down, and no number was used up.
		asOfficer(post(requests()).content(body("The first", this.itDivision, ONE_ITEM, null)))
			.andExpect(jsonPath("$.requestNumber", matchesPattern("PR-\\d{4}-0001")));
	}

	@Test
	void aDepartmentManagerAsksForTheirOwnDepartmentAndNamesOnlyCasesTheyMaySee() throws Exception {
		// Left out, the department is the one the writer is placed in.
		asManager(post(requests()).content(body("Laptop for the new officer", null, ONE_ITEM, null)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.department.id").value(this.itDivision))
			.andExpect(jsonPath("$.requestedBy.displayName").value("Chandra Bandara"));
		asManager(post(requests()).content(body("For someone else", this.finance, ONE_ITEM, null)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.department-not-allowed"));

		// A case reported in another department is none of their business, so it cannot be named.
		JoinedMember clerk = join(this.a, "Anoma Dissanayake", "STAFF", this.finance);
		String elsewhere = reportedCase(clerk.session(), this.a, "Printer in Finance is broken");
		asManager(post(requests()).content(body("x", null, ONE_ITEM, "\"caseId\": \"" + elsewhere + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		String own = reportedCase(this.manager.session(), this.a, "My monitor flickers");
		asManager(post(requests()).content(body("New monitor", null, ONE_ITEM, "\"caseId\": \"" + own + "\"")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.linkedCase.id").value(own));
	}

	// --- who sees which requests, and who may change them -----------------------------------

	@Test
	void everyoneSeesTheirOwnADepartmentManagerTheirDepartmentsAndThoseWhoLookAfterProcurementAll()
			throws Exception {
		JoinedMember financeManager = join(this.a, "Ruwan Perera", "DEPARTMENT_MANAGER", this.finance);
		JoinedMember storeKeeper = TestInstitutions.join(this.mockMvc, this.a, "ASSET_MANAGER");
		JoinedMember staff = join(this.a, "Sunil Fernando", "STAFF", this.itDivision);
		String byOfficer = drafted("Switch for the IT division");
		String byManager = requests() + "/"
				+ id(asManager(post(requests()).content(body("Laptop for the IT division", null, ONE_ITEM, null))));
		String forFinance = requests() + "/" + id(as(financeManager.session(),
				post(requests()).content(body("Printer for Finance", null, ONE_ITEM, null))));

		for (MockHttpSession all : new MockHttpSession[] { this.officer.session(),
				this.a.administrator().session(), storeKeeper.session() }) {
			as(all, get(requests())).andExpect(status().isOk())
				.andExpect(jsonPath("$.page.totalElements").value(3));
			as(all, get(forFinance)).andExpect(status().isOk());
		}

		// The IT division's manager sees what was asked for the IT division, whoever asked.
		asManager(get(requests())).andExpect(jsonPath("$.content[*].id",
				containsInAnyOrder(idOf(byOfficer), idOf(byManager))));
		asManager(get(requests() + "?mine=true")).andExpect(jsonPath("$.content[*].id", contains(idOf(byManager))));
		asManager(get(byOfficer)).andExpect(status().isOk());
		asManager(get(byOfficer + "/timeline")).andExpect(status().isOk());
		asManager(get(byOfficer + "/quotations")).andExpect(status().isOk());
		for (String hidden : new String[] { "", "/timeline", "/quotations" }) {
			asManager(get(forFinance + hidden)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("procurement.not-found"));
		}
		as(financeManager.session(), get(requests()))
			.andExpect(jsonPath("$.content[*].id", contains(idOf(forFinance))));
		// Narrowing the list never widens it.
		as(financeManager.session(), get(requests() + "?departmentId=" + this.itDivision))
			.andExpect(jsonPath("$.page.totalElements").value(0));

		// Seeing is not changing: only whoever wrote it and those who look after procurement.
		String change = body("Taken over", this.itDivision, ONE_ITEM, "\"version\": 0");
		asManager(put(byOfficer).content(change)).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.change-not-allowed"));
		move(this.manager.session(), byOfficer, "CANCELLED", "Not needed").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.change-not-allowed"));
		asManager(post(byOfficer + "/quotations").content("""
				{"supplier": "Lanka Computers", "quotedOn": "%s", "amount": 100}""".formatted(TODAY)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.change-not-allowed"));
		as(storeKeeper.session(), put(byManager).content(change)).andExpect(status().isOk())
			.andExpect(jsonPath("$.title").value("Taken over"));
		// One they cannot see is not there, whatever they try on it.
		asManager(put(forFinance).content(change)).andExpect(status().isNotFound());

		// Ordinary staff have nothing to do with procurement requests.
		as(staff.session(), get(requests())).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.forbidden"));
		as(staff.session(), get(byOfficer)).andExpect(status().isForbidden());
		as(staff.session(), post(requests()).content(body("x", this.itDivision, ONE_ITEM, null)))
			.andExpect(status().isForbidden());
	}

	@Test
	void theListIsNarrowedAndSorted() throws Exception {
		String caseId = reportedCase(this.officer.session(), this.a, "Core switch is dead");
		String theSwitch = asset("Cisco Catalyst 2960 switch");
		String first = idOf(drafted("Replacement power supply"));
		String second = id(asOfficer(post(requests()).content("""
				{"kind": "SOFTWARE", "title": "Antivirus licences", "justification": "They run out.",
				 "departmentId": "%s", "caseId": "%s", "assetId": "%s", "items": %s}
				""".formatted(this.finance, caseId, theSwitch, ONE_ITEM))));
		move(requests() + "/" + second, "SUBMITTED", null).andExpect(status().isOk());

		asOfficer(get(requests())).andExpect(jsonPath("$.content[*].id", contains(second, first)));
		asOfficer(get(requests() + "?sort=requestNumber,asc"))
			.andExpect(jsonPath("$.content[*].id", contains(first, second)));
		asOfficer(get(requests() + "?status=SUBMITTED")).andExpect(jsonPath("$.content[*].id", contains(second)));
		asOfficer(get(requests() + "?kind=EQUIPMENT")).andExpect(jsonPath("$.content[*].id", contains(first)));
		asOfficer(get(requests() + "?departmentId=" + this.finance))
			.andExpect(jsonPath("$.content[*].id", contains(second)));
		asOfficer(get(requests() + "?requestedBy=" + this.manager.membershipId()))
			.andExpect(jsonPath("$.page.totalElements").value(0));
		asOfficer(get(requests() + "?caseId=" + caseId)).andExpect(jsonPath("$.content[*].id", contains(second)));
		asOfficer(get(requests() + "?assetId=" + theSwitch)).andExpect(jsonPath("$.content[*].id", contains(second)));
		asOfficer(get(requests() + "?q=ANTIVIRUS")).andExpect(jsonPath("$.content[*].id", contains(second)));
		asOfficer(get(requests() + "?q=-0001")).andExpect(jsonPath("$.content[*].id", contains(first)));
		asOfficer(get(requests() + "?q=%25")).andExpect(jsonPath("$.page.totalElements").value(0));
		asOfficer(get(requests() + "?sort=title")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
		asOfficer(get(requests() + "?status=LOST")).andExpect(status().isBadRequest());
	}

	@Test
	void theListIsNarrowedToWhatIsStillOpenAndToWhatWaitsForADecision() throws Exception {
		String draft = idOf(drafted("Still being written"));
		String handedIn = drafted("Handed in");
		move(handedIn, "SUBMITTED", null).andExpect(status().isOk());
		String departmentAgreed = drafted("The department agreed");
		move(departmentAgreed, "SUBMITTED", null).andExpect(status().isOk());
		asManager(post(departmentAgreed + "/approve").content("{}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DEPARTMENT_APPROVED"));
		String rejected = drafted("Rejected");
		move(rejected, "SUBMITTED", null).andExpect(status().isOk());
		asManager(post(rejected + "/reject").content("{\"reason\": \"Not this year.\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("REJECTED"));
		String cancelled = drafted("Cancelled");
		move(cancelled, "CANCELLED", "Entered twice.").andExpect(status().isOk());
		String forFinance = id(asOfficer(post(requests()).content(body("For Finance", this.finance, ONE_ITEM, null))));
		move(requests() + "/" + forFinance, "SUBMITTED", null).andExpect(status().isOk());

		asOfficer(get(requests() + "?open=true")).andExpect(jsonPath("$.content[*].id",
				containsInAnyOrder(draft, idOf(handedIn), idOf(departmentAgreed), forFinance)));
		asOfficer(get(requests() + "?open=false"))
			.andExpect(jsonPath("$.content[*].id", containsInAnyOrder(idOf(rejected), idOf(cancelled))));
		asOfficer(get(requests() + "?awaitingDecision=true"))
			.andExpect(jsonPath("$.content[*].id", containsInAnyOrder(idOf(handedIn), idOf(departmentAgreed), forFinance)));
		asOfficer(get(requests() + "?awaitingDecision=false"))
			.andExpect(jsonPath("$.content[*].id", containsInAnyOrder(draft, idOf(rejected), idOf(cancelled))));
		// They narrow together with everything else.
		asOfficer(get(requests() + "?open=true&awaitingDecision=false"))
			.andExpect(jsonPath("$.content[*].id", contains(draft)));
		asOfficer(get(requests() + "?awaitingDecision=true&status=DEPARTMENT_APPROVED"))
			.andExpect(jsonPath("$.content[*].id", contains(idOf(departmentAgreed))));
		asOfficer(get(requests() + "?awaitingDecision=true&departmentId=" + this.finance))
			.andExpect(jsonPath("$.content[*].id", contains(forFinance)));

		// Narrowing never widens what a member sees: the manager still gets their department only,
		// and the list holds exactly what the headline number counts.
		asManager(get(requests() + "?awaitingDecision=true"))
			.andExpect(jsonPath("$.content[*].id", containsInAnyOrder(idOf(handedIn), idOf(departmentAgreed))));
		asManager(get(base(this.a) + "/reports/overview"))
			.andExpect(jsonPath("$.procurement.awaitingDecision").value(2));
		asAdminOf(this.a, get(requests() + "?awaitingDecision=true"))
			.andExpect(jsonPath("$.page.totalElements").value(3));
		asAdminOf(this.a, get(base(this.a) + "/reports/overview"))
			.andExpect(jsonPath("$.procurement.awaitingDecision").value(3));
		asAdminOf(this.b, get(requests(this.b) + "?open=true")).andExpect(jsonPath("$.page.totalElements").value(0));

		asOfficer(get(requests() + "?open=perhaps")).andExpect(status().isBadRequest());
	}

	// --- changing a draft -------------------------------------------------------------------

	@Test
	void aDraftIsChangedWithItsItemsAndWhatChangedIsWrittenDown() throws Exception {
		String url = drafted("Replacement power supply");

		asOfficer(put(url).content("""
				{"kind": "REPAIR_SERVICE", "title": "Repair of the power supply", "justification": "The old one failed.",
				 "neededBy": "%s", "version": 0,
				 "items": [{"description": "Power supply PWR-C2-640WAC", "quantity": 2, "estimatedUnitPrice": 12500},
				           {"description": "Rack fan", "quantity": 1, "estimatedUnitPrice": 1500}]}
				""".formatted(TODAY.plusDays(7))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("REPAIR_SERVICE"))
			// Left out, the department stays.
			.andExpect(jsonPath("$.department.id").value(this.itDivision))
			.andExpect(jsonPath("$.items[*].lineNumber", contains(1, 2)))
			.andExpect(jsonPath("$.items[0].quantity").value(2))
			.andExpect(jsonPath("$.estimatedTotal").value(26500.00))
			.andExpect(jsonPath("$.version").value(1));
		asOfficer(get(url + "/timeline")).andExpect(jsonPath("$.content[*].type", contains("RECORDED", "DETAILS_CHANGED")))
			.andExpect(jsonPath("$.content[1].note")
				.value("Title: Replacement power supply → Repair of the power supply; Kind: Equipment → Repair service;"
						+ " Needed by: (none) → " + TODAY.plusDays(7)
						+ "; Items changed: estimated total Rs 12,500.00 → Rs 26,500.00"));

		// Only the items change: the first line goes, so the fan moves up. The version moves on too.
		String onlyTheFan = """
				{"kind": "REPAIR_SERVICE", "title": "Repair of the power supply", "justification": "The old one failed.",
				 "neededBy": "%s", "version": %d,
				 "items": [{"description": "Rack fan", "quantity": 1, "estimatedUnitPrice": 1500.00}]}
				""";
		asOfficer(put(url).content(onlyTheFan.formatted(TODAY.plusDays(7), 1))).andExpect(status().isOk())
			.andExpect(jsonPath("$.items", hasSize(1)))
			.andExpect(jsonPath("$.items[0].lineNumber").value(1))
			.andExpect(jsonPath("$.items[0].description").value("Rack fan"))
			.andExpect(jsonPath("$.estimatedTotal").value(1500.00))
			.andExpect(jsonPath("$.version").value(2));
		// The same again changes nothing and records nothing.
		asOfficer(put(url).content(onlyTheFan.formatted(TODAY.plusDays(7), 2))).andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(2));
		asOfficer(get(url + "/timeline")).andExpect(jsonPath("$.content", hasSize(3)))
			.andExpect(jsonPath("$.content[2].note")
				.value("Items changed: estimated total Rs 26,500.00 → Rs 1,500.00"));
		// Someone working from an older copy is told.
		asOfficer(put(url).content(onlyTheFan.formatted(TODAY.plusDays(7), 1))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.stale-version"));
		asOfficer(put(url).content("""
				{"kind": "OTHER", "title": "x", "justification": "x", "items": []}"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));

		// The line that was taken off is still on record, marked as removed.
		Assertions
			.assertThat(TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.queryForObject(
							"SELECT count(*) FILTER (WHERE removed_at IS NOT NULL) || ' of ' || count(*)"
									+ " FROM procurement_item WHERE request_id = ?",
							String.class, UUID.fromString(idOf(url)))))
			.isEqualTo("1 of 2");
	}

	@Test
	void whatADraftPointsAtIsCheckedOnlyWhenItIsNewlyChosen() throws Exception {
		String url = drafted("Replacement power supply");
		String change = "{\"kind\": \"EQUIPMENT\", \"title\": \"Replacement power supply\","
				+ " \"justification\": \"The old one failed.\", \"items\": " + ONE_ITEM + ", %s, \"version\": %d}";

		asOfficer(put(url).content(change.formatted("\"departmentId\": \"" + UUID.randomUUID() + "\"", 0)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("department.not-found"));
		asOfficer(put(url).content(change.formatted("\"caseId\": \"" + UUID.randomUUID() + "\"", 0)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		asOfficer(put(url).content(change.formatted("\"departmentId\": \"" + this.finance + "\"", 0)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.department.name").value("Finance Division"));
		asOfficer(get(url + "/timeline"))
			.andExpect(jsonPath("$.content[1].note").value("Department: IT Division → Finance Division"));
	}

	// --- handing in, sending back, cancelling ------------------------------------------------

	@Test
	void aRequestIsHandedInSentBackAndCancelled() throws Exception {
		String url = requests() + "/"
				+ id(asOfficer(post(requests()).content(body("Replacement power supply", this.itDivision, null, null))));
		String change = body("Replacement power supply", null, ONE_ITEM, "\"version\": %d");

		move(url, "SUBMITTED", null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.items-required"));
		asOfficer(put(url).content(change.formatted(0))).andExpect(status().isOk());

		move(url, "SUBMITTED", null).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("SUBMITTED"))
			.andExpect(jsonPath("$.submittedAt", notNullValue()))
			.andExpect(jsonPath("$.nextStatuses", contains("DRAFT", "DEPARTMENT_APPROVED", "REJECTED", "CANCELLED")));
		// What it asks for is fixed now.
		asOfficer(put(url).content(change.formatted(2))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.not-draft"));
		move(url, "SUBMITTED", null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.invalid-status-transition"));

		move(url, "DRAFT", null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.note-required"));
		move(url, "DRAFT", "The quantity is wrong.").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DRAFT"))
			.andExpect(jsonPath("$.submittedAt").doesNotExist());
		asOfficer(put(url).content(change.formatted(3))).andExpect(status().isOk());
		move(url, "SUBMITTED", "Corrected.").andExpect(status().isOk());

		move(url, "CANCELLED", " ").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.note-required"));
		move(url, "CANCELLED", "The budget was withdrawn.").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CANCELLED"))
			.andExpect(jsonPath("$.cancelledReason").value("The budget was withdrawn."))
			// It says it had been handed in.
			.andExpect(jsonPath("$.submittedAt", notNullValue()))
			.andExpect(jsonPath("$.nextStatuses", empty()));
		// Cancelled is final.
		move(url, "DRAFT", "Again").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.invalid-status-transition"));
		asOfficer(put(url).content(change.formatted(5))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.cancelled"));
		asOfficer(post(url + "/quotations").content("""
				{"supplier": "Lanka Computers", "quotedOn": "%s", "amount": 100}""".formatted(TODAY)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.cancelled"));

		asOfficer(get(url + "/timeline"))
			.andExpect(jsonPath("$.content[*].type", contains("RECORDED", "DETAILS_CHANGED", "STATUS_CHANGED",
					"STATUS_CHANGED", "STATUS_CHANGED", "STATUS_CHANGED")))
			.andExpect(jsonPath("$.content[2].fromStatus").value("DRAFT"))
			.andExpect(jsonPath("$.content[2].toStatus").value("SUBMITTED"))
			.andExpect(jsonPath("$.content[2].note").doesNotExist())
			.andExpect(jsonPath("$.content[3].note").value("The quantity is wrong."))
			.andExpect(jsonPath("$.content[5].toStatus").value("CANCELLED"))
			.andExpect(jsonPath("$.content[5].note").value("The budget was withdrawn."));
		asOfficer(get(url + "/timeline?sort=occurredAt,desc"))
			.andExpect(jsonPath("$.content[0].toStatus").value("CANCELLED"));
		// Approving says more than a note, so it has a request of its own.
		asOfficer(post(url + "/status").content("{\"status\": \"APPROVED\"}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.status-has-own-request"));
		asOfficer(post(url + "/status").content("{\"status\": \"PAID\"}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));
	}

	// --- what a case and an asset are told --------------------------------------------------

	@Test
	void theCaseARequestCameFromIsToldFromTheMomentItIsHandedIn() throws Exception {
		JoinedMember staff = join(this.a, "Sunil Fernando", "STAFF", this.itDivision);
		String caseId = reportedCase(staff.session(), this.a, "Core switch is dead");
		String timeline = base(this.a) + "/cases/" + caseId + "/timeline";
		String url = requests() + "/" + id(asOfficer(post(requests()).content(body("Replacement power supply",
				this.itDivision, ONE_ITEM, "\"caseId\": \"" + caseId + "\""))));

		// A draft is nobody else's business yet.
		as(staff.session(), get(timeline)).andExpect(jsonPath("$.content[*].type", contains("REPORTED")));

		move(url, "SUBMITTED", null).andExpect(status().isOk());
		move(url, "DRAFT", "The quantity is wrong.").andExpect(status().isOk());
		move(url, "SUBMITTED", null).andExpect(status().isOk());
		move(url, "CANCELLED", "The supplier repaired it after all.").andExpect(status().isOk());

		// Whoever reported the case reads it there, without being let into the request.
		as(staff.session(), get(timeline))
			.andExpect(jsonPath("$.content[*].type", contains("REPORTED", "PROCUREMENT_SUBMITTED",
					"PROCUREMENT_RETURNED", "PROCUREMENT_SUBMITTED", "PROCUREMENT_CANCELLED")))
			.andExpect(jsonPath("$.content[1].note",
					matchesPattern("PR-\\d{4}-0001: Replacement power supply \\(estimated Rs 12,500\\.00\\)")))
			.andExpect(jsonPath("$.content[1].actor.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.content[2].note", matchesPattern(
					"PR-\\d{4}-0001: Replacement power supply\\. Sent back to be changed: The quantity is wrong\\.")))
			.andExpect(jsonPath("$.content[4].note", matchesPattern(
					"PR-\\d{4}-0001: Replacement power supply\\. Cancelled: The supplier repaired it after all\\.")));
		as(staff.session(), get(url)).andExpect(status().isForbidden());
		// The case itself is left where it was.
		asOfficer(get(base(this.a) + "/cases/" + caseId)).andExpect(jsonPath("$.status").value("REPORTED"));

		// A draft that is given up was never anybody else's business.
		String second = requests() + "/" + id(asOfficer(post(requests()).content(body("Never handed in",
				this.itDivision, ONE_ITEM, "\"caseId\": \"" + caseId + "\""))));
		move(second, "CANCELLED", "Entered twice").andExpect(status().isOk());
		asOfficer(get(timeline)).andExpect(jsonPath("$.content", hasSize(5)));
		asOfficer(get(requests() + "?caseId=" + caseId)).andExpect(jsonPath("$.page.totalElements").value(2));
	}

	@Test
	void aRequestShowsInTheServiceHistoryOfItsAssetOnceItIsHandedIn() throws Exception {
		String theSwitch = asset("Cisco Catalyst 2960 switch");
		String history = base(this.a) + "/assets/" + theSwitch + "/service-history";
		String url = requests() + "/" + id(asOfficer(post(requests()).content(body("Replacement power supply",
				this.itDivision, ONE_ITEM, "\"assetId\": \"" + theSwitch + "\""))));

		asOfficer(get(history)).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.kind == 'PROCUREMENT')]", empty()));

		move(url, "SUBMITTED", null).andExpect(status().isOk());
		asOfficer(get(history)).andExpect(jsonPath("$[?(@.kind == 'PROCUREMENT')]", hasSize(1)))
			.andExpect(jsonPath("$[?(@.kind == 'PROCUREMENT')].id", contains(idOf(url))))
			.andExpect(jsonPath("$[?(@.kind == 'PROCUREMENT')].summary", contains("Replacement power supply")))
			.andExpect(jsonPath("$[?(@.kind == 'PROCUREMENT')].status", contains("SUBMITTED")));

		// Taken back, it is a draft again and nothing has been asked for.
		move(url, "DRAFT", "The quantity is wrong.").andExpect(status().isOk());
		asOfficer(get(history)).andExpect(jsonPath("$[?(@.kind == 'PROCUREMENT')]", empty()));

		// Cancelled after it was handed in, it stays, because it did name the asset.
		move(url, "SUBMITTED", null).andExpect(status().isOk());
		move(url, "CANCELLED", "No budget").andExpect(status().isOk());
		asOfficer(get(history)).andExpect(jsonPath("$[?(@.kind == 'PROCUREMENT')].status", contains("CANCELLED")));
	}

	// --- one institution and another --------------------------------------------------------

	@Test
	void oneInstitutionCannotReachAnothersRequests() throws Exception {
		String url = drafted("Replacement power supply");
		String id = idOf(url);
		String caseOfA = reportedCase(this.officer.session(), this.a, "Core switch is dead");
		String theSwitch = asset("Cisco Catalyst 2960 switch");
		String departmentOfB = department(this.b, "ADM", "Administration");
		MockHttpSession adminOfB = this.b.administrator().session();

		// Through their own institution it does not exist; through ours they are not a member.
		as(adminOfB, get(requests(this.b) + "/" + id)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("procurement.not-found"));
		as(adminOfB, post(requests(this.b) + "/" + id + "/status").content("{\"status\": \"SUBMITTED\"}"))
			.andExpect(status().isNotFound());
		as(adminOfB, get(requests(this.b) + "/" + id + "/quotations")).andExpect(status().isNotFound());
		as(adminOfB, get(requests(this.b))).andExpect(jsonPath("$.page.totalElements").value(0));
		as(adminOfB, get(url)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(adminOfB, get(requests())).andExpect(status().isNotFound());

		// Nor can their requests point at anything of ours.
		as(adminOfB, post(requests(this.b)).content(body("x", this.itDivision, ONE_ITEM, null)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("department.not-found"));
		as(adminOfB, post(requests(this.b)).content(body("x", departmentOfB, ONE_ITEM,
				"\"caseId\": \"" + caseOfA + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		as(adminOfB, post(requests(this.b)).content(body("x", departmentOfB, ONE_ITEM,
				"\"assetId\": \"" + theSwitch + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));

		as(TestSessions.signInAsAdmin(this.mockMvc), get(requests())).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("institution.platform-administrator-not-allowed"));
		this.mockMvc.perform(get(requests())).andExpect(status().isUnauthorized());
		// Ours is untouched.
		asOfficer(get(url)).andExpect(jsonPath("$.status").value("DRAFT")).andExpect(jsonPath("$.version").value(0));
	}

	// --- the database -----------------------------------------------------------------------

	@Test
	void theDatabaseHoldsTheRulesOfRequestsAndItemsItself() throws Exception {
		UUID request = UUID.fromString(idOf(drafted("Replacement power supply")));
		UUID handedIn = UUID.fromString(idOf(drafted("Rack fan")));
		move(requests() + "/" + handedIn, "SUBMITTED", null).andExpect(status().isOk());
		UUID departmentOfB = UUID.fromString(department(this.b, "ADM", "Administration"));
		UUID admin = TestData.adminId(this.jdbcTemplate);
		UUID me = this.officer.membershipId();

		refusedIn(this.a, "UPDATE procurement_request SET status = 'LOST' WHERE id = ?",
				"ck_procurement_request_status", request);
		refusedIn(this.a, "UPDATE procurement_request SET kind = 'FURNITURE' WHERE id = ?",
				"ck_procurement_request_kind", request);
		refusedIn(this.a, "UPDATE procurement_request SET title = ' ' WHERE id = ?", "ck_procurement_request_title",
				request);
		refusedIn(this.a, "UPDATE procurement_request SET justification = ' ' WHERE id = ?",
				"ck_procurement_request_justification", request);
		// A draft has not been handed in, and a submitted request says when it was.
		refusedIn(this.a, "UPDATE procurement_request SET submitted_at = now() WHERE id = ?",
				"ck_procurement_request_submitted", request);
		refusedIn(this.a, "UPDATE procurement_request SET submitted_at = NULL WHERE id = ?",
				"ck_procurement_request_submitted", handedIn);
		// Exactly the cancelled requests say why.
		refusedIn(this.a, "UPDATE procurement_request SET status = 'CANCELLED' WHERE id = ?",
				"ck_procurement_request_cancelled_reason", request);
		refusedIn(this.a, "UPDATE procurement_request SET cancelled_reason = 'Why not' WHERE id = ?",
				"ck_procurement_request_cancelled_reason", request);
		// A request is for a department of its own institution, and numbers are not used twice.
		refusedIn(this.a, "UPDATE procurement_request SET department_id = ? WHERE id = ?",
				"fk_procurement_request_department", departmentOfB, request);
		refusedIn(this.a,
				"UPDATE procurement_request SET request_number = (SELECT request_number FROM procurement_request WHERE id = ?) WHERE id = ?",
				"uq_procurement_request_number", handedIn, request);

		String line = """
				INSERT INTO procurement_item (institution_id, request_id, line_number, description, quantity,
				                              estimated_unit_price, created_by, updated_by)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?)
				""";
		refusedIn(this.a, line, "uq_procurement_item_current", this.a.id(), request, 1, "Fan", 1, 10, admin, admin);
		refusedIn(this.a, line, "ck_procurement_item_quantity", this.a.id(), request, 2, "Fan", 0, 10, admin, admin);
		refusedIn(this.a, line, "ck_procurement_item_price", this.a.id(), request, 2, "Fan", 1, -1, admin, admin);
		refusedIn(this.a, line, "ck_procurement_item_description", this.a.id(), request, 2, " ", 1, 10, admin, admin);
		refusedIn(this.a, line, "ck_procurement_item_line_number", this.a.id(), request, 0, "Fan", 1, 10, admin,
				admin);
		refusedIn(this.a, "UPDATE procurement_item SET removed_at = now() WHERE request_id = ?",
				"ck_procurement_item_removed", request);
		// Another institution can neither add to our request nor see it.
		refusedIn(this.b, line, "row-level security", this.a.id(), request, 2, "Fan", 1, 10, admin, admin);
		Assertions
			.assertThat(TestData.inInstitution(this.transactionTemplate, this.b.id(),
					() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM procurement_request", Integer.class)))
			.isZero();
		// Nothing is ever deleted, and the timeline is only added to.
		refusedIn(this.a, "DELETE FROM procurement_request WHERE id = ?", "permission denied", request);
		refusedIn(this.a, "DELETE FROM procurement_item WHERE request_id = ?", "permission denied", request);
		refusedIn(this.a, "UPDATE procurement_activity SET note = 'Rewritten' WHERE request_id = ?",
				"permission denied", request);
		refusedIn(this.a,
				"INSERT INTO procurement_activity (institution_id, request_id, activity_type, actor) VALUES (?, ?, 'APPROVED', ?)",
				"ck_procurement_activity_type", this.a.id(), request, me);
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
