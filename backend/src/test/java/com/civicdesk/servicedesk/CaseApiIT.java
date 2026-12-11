package com.civicdesk.servicedesk;

import java.time.Year;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Reporting, finding and correcting IT cases, end to end. Two institutions exist in every
 * test, so each one doubles as a check that they stay apart.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class CaseApiIT {

	private static final int YEAR = Year.now(ZoneId.of("Asia/Colombo")).getValue();

	private static final String SOFTWARE_REQUEST = """
			{"type": "SERVICE_REQUEST", "category": "SOFTWARE", "title": "%s", "description": "Please help."}
			""";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private Institution a;

	private Institution b;

	@BeforeEach
	void twoActiveInstitutions() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
	}

	private static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	private static String cases(Institution institution) {
		return base(institution) + "/cases";
	}

	private ResultActions as(MockHttpSession session, MockHttpServletRequestBuilder request) throws Exception {
		return this.mockMvc.perform(request.session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	private ResultActions asAdminOf(Institution institution, MockHttpServletRequestBuilder request) throws Exception {
		return as(institution.administrator().session(), request);
	}

	private String id(ResultActions created) throws Exception {
		return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
				"$.id");
	}

	private String report(Institution institution, MockHttpSession session, String title) throws Exception {
		return id(as(session, post(cases(institution)).content(SOFTWARE_REQUEST.formatted(title))));
	}

	private String department(Institution institution, String code) throws Exception {
		return id(asAdminOf(institution, post(base(institution) + "/departments")
			.content("{\"code\": \"%s\", \"name\": \"Department %s\"}".formatted(code, code))));
	}

	private String location(Institution institution, String code) throws Exception {
		return id(asAdminOf(institution, post(base(institution) + "/locations")
			.content("{\"code\": \"%s\", \"name\": \"Location %s\", \"type\": \"CENTRE\"}".formatted(code, code))));
	}

	/** Joins the institution with the given roles and is placed in a department and at a location. */
	private JoinedMember join(Institution institution, String departmentId, String locationId, String... roles)
			throws Exception {
		JoinedMember member = TestInstitutions.join(this.mockMvc, institution, roles);
		asAdminOf(institution, put(base(institution) + "/members/" + member.membershipId()).content("""
				{"roles": [%s], "departmentId": %s, "locationId": %s}
				""".formatted("\"" + String.join("\", \"", roles) + "\"", quoted(departmentId), quoted(locationId))))
			.andExpect(status().isOk());
		return member;
	}

	private static String quoted(String value) {
		return (value != null) ? "\"" + value + "\"" : "null";
	}

	// --- reporting --------------------------------------------------------------------------

	@Test
	void aMemberOfStaffReportsACaseFiledUnderTheirOwnDepartmentAndLocation() throws Exception {
		String it = department(this.a, "IT");
		String polonnaruwa = location(this.a, "CENTRE-POLONNARUWA");
		JoinedMember staff = join(this.a, it, polonnaruwa, "STAFF");

		String reported = as(staff.session(), post(cases(this.a)).content("""
				{"type": "EQUIPMENT_REPAIR", "category": "COMPUTER", "priority": "HIGH",
				 "title": "  Desktop computer will not start ", "description": "No power light since this morning.",
				 "equipmentDescription": "Dell OptiPlex desktop", "equipmentIdentifier": "BOR/POL/PC/017"}
				"""))
			.andExpect(status().isCreated())
			.andExpect(header().exists("Location"))
			.andExpect(jsonPath("$.caseNumber").value("IT-" + YEAR + "-0001"))
			.andExpect(jsonPath("$.type").value("EQUIPMENT_REPAIR"))
			.andExpect(jsonPath("$.category").value("COMPUTER"))
			.andExpect(jsonPath("$.priority").value("HIGH"))
			.andExpect(jsonPath("$.status").value("REPORTED"))
			.andExpect(jsonPath("$.title").value("Desktop computer will not start"))
			.andExpect(jsonPath("$.equipmentIdentifier").value("BOR/POL/PC/017"))
			.andExpect(jsonPath("$.reportedBy.membershipId").value(staff.membershipId().toString()))
			.andExpect(jsonPath("$.reportedBy.displayName").value("Invited Person"))
			.andExpect(jsonPath("$.assignedTo").doesNotExist())
			// Not stated in the request, so taken from where the reporter is placed.
			.andExpect(jsonPath("$.department.code").value("IT"))
			.andExpect(jsonPath("$.location.code").value("CENTRE-POLONNARUWA"))
			.andExpect(jsonPath("$.version").value(0))
			.andReturn()
			.getResponse()
			.getContentAsString();
		UUID caseId = UUID.fromString(JsonPath.read(reported, "$.id"));

		// Reporting is the first entry in the case's history, in the reporter's name.
		List<Map<String, Object>> history = TestData.inInstitution(this.transactionTemplate, this.a.id(),
				() -> this.jdbcTemplate.queryForList(
						"SELECT activity_type, actor, to_status FROM service_case_activity WHERE case_id = ?", caseId));
		assertThat(history).singleElement()
			.satisfies((entry) -> assertThat(entry).containsEntry("activity_type", "REPORTED")
				.containsEntry("actor", staff.membershipId())
				.containsEntry("to_status", "REPORTED"));
	}

	@Test
	void priorityIsNormalUnlessStatedAndTheReporterMayFileUnderAnotherDepartment() throws Exception {
		String it = department(this.a, "IT");
		String finance = department(this.a, "FIN");
		JoinedMember staff = join(this.a, it, null, "STAFF");

		as(staff.session(), post(cases(this.a)).content("""
				{"type": "SERVICE_REQUEST", "category": "PRINTER", "title": "Printer jam", "description": "Third floor.",
				 "departmentId": "%s"}
				""".formatted(finance))).andExpect(status().isCreated())
			.andExpect(jsonPath("$.priority").value("NORMAL"))
			.andExpect(jsonPath("$.department.code").value("FIN"))
			.andExpect(jsonPath("$.location").doesNotExist());
	}

	@Test
	void aReportMustSayWhatKindOfCaseItIsAndDescribeTheProblem() throws Exception {
		MockHttpSession admin = this.a.administrator().session();

		as(admin, post(cases(this.a)).content("{\"category\": \"SOFTWARE\", \"title\": \"T\", \"description\": \"D\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("type"));
		as(admin, post(cases(this.a))
			.content("{\"type\": \"SERVICE_REQUEST\", \"category\": \"SOFTWARE\", \"title\": \" \", \"description\": \"D\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("title"));
		as(admin, post(cases(this.a))
			.content("{\"type\": \"SERVICE_REQUEST\", \"category\": \"SOFTWARE\", \"title\": \"T\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("description"));
		as(admin, post(cases(this.a))
			.content("{\"type\": \"SERVICE_REQUEST\", \"category\": \"GARDENING\", \"title\": \"T\", \"description\": \"D\"}"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void aCaseCanOnlyBeFiledUnderItsOwnInstitutionsActiveDepartmentsAndLocations() throws Exception {
		String foreign = department(this.b, "IT");
		String retired = location(this.a, "OLD");
		asAdminOf(this.a, post(base(this.a) + "/locations/" + retired + "/deactivate")).andExpect(status().isOk());
		String request = """
				{"type": "SERVICE_REQUEST", "category": "OTHER", "title": "T", "description": "D", %s}
				""";

		asAdminOf(this.a, post(cases(this.a)).content(request.formatted("\"departmentId\": \"" + foreign + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("department.not-found"));
		asAdminOf(this.a, post(cases(this.a)).content(request.formatted("\"locationId\": \"" + retired + "\"")))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("location.inactive"));

		// Neither refused report used up a case number.
		asAdminOf(this.a, post(cases(this.a)).content(SOFTWARE_REQUEST.formatted("First real case")))
			.andExpect(jsonPath("$.caseNumber").value("IT-" + YEAR + "-0001"));
	}

	// --- case numbers -----------------------------------------------------------------------

	@Test
	void caseNumbersRunInOrderWithinAnInstitutionAndSeparatelyInEach() throws Exception {
		MockHttpSession adminOfA = this.a.administrator().session();
		MockHttpSession adminOfB = this.b.administrator().session();

		as(adminOfA, post(cases(this.a)).content(SOFTWARE_REQUEST.formatted("A one")))
			.andExpect(jsonPath("$.caseNumber").value("IT-" + YEAR + "-0001"));
		as(adminOfA, post(cases(this.a)).content(SOFTWARE_REQUEST.formatted("A two")))
			.andExpect(jsonPath("$.caseNumber").value("IT-" + YEAR + "-0002"));
		// Institution B has its own numbering, starting from 1.
		as(adminOfB, post(cases(this.b)).content(SOFTWARE_REQUEST.formatted("B one")))
			.andExpect(jsonPath("$.caseNumber").value("IT-" + YEAR + "-0001"));
		as(adminOfA, post(cases(this.a)).content(SOFTWARE_REQUEST.formatted("A three")))
			.andExpect(jsonPath("$.caseNumber").value("IT-" + YEAR + "-0003"));
	}

	/** Many people report at the same instant: every case still gets its own number, with none skipped. */
	@Test
	void casesReportedAtTheSameMomentNeverShareANumber() throws Exception {
		int reports = 12;
		List<JoinedMember> reporters = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			reporters.add(TestInstitutions.join(this.mockMvc, this.a, "STAFF"));
		}
		CountDownLatch start = new CountDownLatch(1);
		List<Future<String>> pending = new ArrayList<>();

		try (ExecutorService executor = Executors.newFixedThreadPool(reports)) {
			for (int i = 0; i < reports; i++) {
				MockHttpSession session = reporters.get(i % reporters.size()).session();
				String title = "Simultaneous " + i;
				pending.add(executor.submit(() -> {
					start.await();
					String response = as(session, post(cases(this.a)).content(SOFTWARE_REQUEST.formatted(title)))
						.andExpect(status().isCreated())
						.andReturn()
						.getResponse()
						.getContentAsString();
					return JsonPath.<String>read(response, "$.caseNumber");
				}));
			}
			start.countDown();

			List<String> numbers = new ArrayList<>();
			for (Future<String> result : pending) {
				numbers.add(result.get());
			}
			List<String> expected = new ArrayList<>();
			for (int n = 1; n <= reports; n++) {
				expected.add("IT-%d-%04d".formatted(YEAR, n));
			}
			assertThat(numbers).containsExactlyInAnyOrderElementsOf(expected);
		}
	}

	// --- who sees which cases ---------------------------------------------------------------

	@Test
	void eachPersonSeesTheCasesTheirRoleAllows() throws Exception {
		String it = department(this.a, "IT");
		String finance = department(this.a, "FIN");
		JoinedMember itStaff = join(this.a, it, null, "STAFF");
		JoinedMember financeStaff = join(this.a, finance, null, "STAFF");
		JoinedMember financeManager = join(this.a, finance, null, "DEPARTMENT_MANAGER");
		JoinedMember officer = join(this.a, null, null, "IT_OFFICER");
		String itCase = report(this.a, itStaff.session(), "Case from IT");
		String financeCase = report(this.a, financeStaff.session(), "Case from Finance");
		String managersCase = report(this.a, financeManager.session(), "Case from the manager");
		report(this.b, this.b.administrator().session(), "Case in another institution");

		// Staff: only what they reported themselves.
		as(itStaff.session(), get(cases(this.a))).andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].title", contains("Case from IT")));
		as(itStaff.session(), get(cases(this.a) + "/" + itCase)).andExpect(status().isOk());
		as(itStaff.session(), get(cases(this.a) + "/" + financeCase)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));

		// A department manager: their own, plus everything in their department.
		as(financeManager.session(), get(cases(this.a)))
			.andExpect(jsonPath("$.content[*].title", containsInAnyOrder("Case from Finance", "Case from the manager")));
		as(financeManager.session(), get(cases(this.a) + "/" + financeCase)).andExpect(status().isOk());
		as(financeManager.session(), get(cases(this.a) + "/" + itCase)).andExpect(status().isNotFound());
		// "Only mine" narrows further.
		as(financeManager.session(), get(cases(this.a)).param("mine", "true"))
			.andExpect(jsonPath("$.content[*].title", contains("Case from the manager")));

		// IT staff and the administrator: everything in this institution, newest first.
		for (MockHttpSession everything : List.of(officer.session(), this.a.administrator().session())) {
			as(everything, get(cases(this.a)))
				.andExpect(jsonPath("$.content[*].title",
						contains("Case from the manager", "Case from Finance", "Case from IT")))
				.andExpect(jsonPath("$.page.totalElements").value(3));
			as(everything, get(cases(this.a) + "/" + managersCase)).andExpect(status().isOk());
		}
	}

	@Test
	void casesCanBeSearchedFilteredAndSorted() throws Exception {
		String it = department(this.a, "IT");
		MockHttpSession admin = this.a.administrator().session();
		as(admin, post(cases(this.a)).content("""
				{"type": "EQUIPMENT_REPAIR", "category": "PRINTER", "priority": "URGENT", "title": "Printer smoking",
				 "description": "Switch it off!", "departmentId": "%s"}
				""".formatted(it))).andExpect(status().isCreated());
		as(admin, post(cases(this.a)).content(SOFTWARE_REQUEST.formatted("Install antivirus")))
			.andExpect(status().isCreated());

		as(admin, get(cases(this.a)).param("q", "PRINTER")).andExpect(jsonPath("$.content[*].title",
				contains("Printer smoking")));
		as(admin, get(cases(this.a)).param("q", "-0002"))
			.andExpect(jsonPath("$.content[*].title", contains("Install antivirus")));
		as(admin, get(cases(this.a)).param("type", "EQUIPMENT_REPAIR"))
			.andExpect(jsonPath("$.content", hasSize(1)));
		as(admin, get(cases(this.a)).param("category", "SOFTWARE"))
			.andExpect(jsonPath("$.content[*].title", contains("Install antivirus")));
		as(admin, get(cases(this.a)).param("priority", "URGENT"))
			.andExpect(jsonPath("$.content[*].title", contains("Printer smoking")));
		as(admin, get(cases(this.a)).param("departmentId", it))
			.andExpect(jsonPath("$.content[*].title", contains("Printer smoking")));
		as(admin, get(cases(this.a)).param("status", "REPORTED")).andExpect(jsonPath("$.content", hasSize(2)));
		as(admin, get(cases(this.a)).param("status", "CLOSED")).andExpect(jsonPath("$.content", hasSize(0)));
		as(admin, get(cases(this.a)).param("sort", "caseNumber,asc").param("size", "1"))
			.andExpect(jsonPath("$.content[*].title", contains("Printer smoking")))
			.andExpect(jsonPath("$.page.totalPages").value(2));
		as(admin, get(cases(this.a)).param("sort", "description")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
		// Characters that mean "anything" in SQL match only themselves.
		as(admin, get(cases(this.a)).param("q", "%")).andExpect(jsonPath("$.content", hasSize(0)));
	}

	// --- correcting a case ------------------------------------------------------------------

	@Test
	void theReporterMayCorrectTheirCaseUntilItStaffHaveStartedOnIt() throws Exception {
		JoinedMember staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember colleague = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		String path = cases(this.a) + "/" + report(this.a, staff.session(), "Emial not working");
		String correction = """
				{"category": "EMAIL_ACCOUNT", "priority": "HIGH", "title": "%s", "description": "Cannot send.", "version": %d}
				""";

		as(staff.session(), put(path).content(correction.formatted("Email not working", 0))).andExpect(status().isOk())
			.andExpect(jsonPath("$.title").value("Email not working"))
			.andExpect(jsonPath("$.category").value("EMAIL_ACCOUNT"))
			.andExpect(jsonPath("$.priority").value("HIGH"))
			.andExpect(jsonPath("$.version").value(1));

		// A colleague cannot even see it, let alone change it.
		as(colleague.session(), put(path).content(correction.formatted("Hijacked", 1)))
			.andExpect(status().isNotFound());
		// An out-of-date copy is refused.
		as(staff.session(), put(path).content(correction.formatted("Stale", 0))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.stale-version"));

		// Once IT staff have started on it, the reporter can no longer rewrite it; IT staff can.
		TestData.inInstitution(this.transactionTemplate, this.a.id(),
				() -> this.jdbcTemplate.update("UPDATE service_case SET status = 'IN_PROGRESS'"));
		as(staff.session(), put(path).content(correction.formatted("Changed my mind", 1)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("case.change-not-allowed"));
		as(officer.session(), put(path).content(correction.formatted("Email not working (Outlook)", 1)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.title").value("Email not working (Outlook)"));

		// And nobody can change a case that is finished.
		TestData.inInstitution(this.transactionTemplate, this.a.id(),
				() -> this.jdbcTemplate.update("UPDATE service_case SET status = 'CANCELLED'"));
		as(officer.session(), put(path).content(correction.formatted("Too late", 2))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.finished"));

		// Every correction that went through is in the history; the refused ones are not.
		Long corrections = TestData.inInstitution(this.transactionTemplate, this.a.id(),
				() -> this.jdbcTemplate.queryForObject(
						"SELECT count(*) FROM service_case_activity WHERE activity_type = 'DETAILS_CHANGED'",
						Long.class));
		assertThat(corrections).isEqualTo(2);
	}

	// --- institutions stay apart ------------------------------------------------------------

	@Test
	void anotherInstitutionsCasesCannotBeSeenOrChangedByAnyone() throws Exception {
		String caseOfA = report(this.a, this.a.administrator().session(), "A's confidential case");
		MockHttpSession adminOfB = this.b.administrator().session();
		String change = "{\"category\": \"OTHER\", \"priority\": \"LOW\", \"title\": \"Taken over\","
				+ " \"description\": \"x\", \"version\": 0}";

		as(adminOfB, get(cases(this.b))).andExpect(jsonPath("$.content", hasSize(0)));
		// Through their own institution's address: the case is not in their institution.
		as(adminOfB, get(cases(this.b) + "/" + caseOfA)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		as(adminOfB, put(cases(this.b) + "/" + caseOfA).content(change)).andExpect(status().isNotFound());
		// Through A's address: they are not a member of A.
		as(adminOfB, get(cases(this.a))).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(adminOfB, post(cases(this.a)).content(SOFTWARE_REQUEST.formatted("Planted"))).andExpect(status().isNotFound());
		// The platform administrator has no way in either.
		as(TestSessions.signInAsAdmin(this.mockMvc), get(cases(this.a))).andExpect(status().isForbidden());
		this.mockMvc.perform(get(cases(this.a))).andExpect(status().isUnauthorized());

		asAdminOf(this.a, get(cases(this.a))).andExpect(jsonPath("$.content[*].title", contains("A's confidential case")));
	}

	/** The database itself keeps cases, their history and their numbering apart. */
	@Test
	void theDatabaseKeepsCasesApartForPlainSql() throws Exception {
		String caseOfA = report(this.a, this.a.administrator().session(), "A's case");
		report(this.b, this.b.administrator().session(), "B's case");

		List<String> titlesSeenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForList("SELECT title FROM service_case", String.class));
		Long historySeenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM service_case_activity", Long.class));
		Long countersSeenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM service_case_number", Long.class));
		Integer changedByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.update("UPDATE service_case SET title = 'Taken over'"));
		Long seenByNobody = this.transactionTemplate.execute(
				(status) -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM service_case", Long.class));

		assertThat(titlesSeenByB).containsExactly("B's case");
		assertThat(historySeenByB).isEqualTo(1);
		assertThat(countersSeenByB).isEqualTo(1);
		assertThat(changedByB).isEqualTo(1);
		assertThat(seenByNobody).isZero();
		asAdminOf(this.a, get(cases(this.a) + "/" + caseOfA)).andExpect(jsonPath("$.title").value("A's case"));
	}

	/** A case's history can be added to but never rewritten or erased, even with plain SQL. */
	@Test
	void caseHistoryCannotBeRewritten() throws Exception {
		report(this.a, this.a.administrator().session(), "A case with a history");

		for (String attempt : new String[] { "UPDATE service_case_activity SET note = 'rewritten'",
				"DELETE FROM service_case_activity", "DELETE FROM service_case" }) {
			Assertions
				.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
						() -> this.jdbcTemplate.update(attempt)))
				.as(attempt)
				.rootCause()
				.hasMessageContaining("permission denied");
		}
	}

}
