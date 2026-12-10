package com.civicdesk.organization;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.Institution;
import com.civicdesk.TestSessions;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import static com.civicdesk.TestCsrf.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Departments and locations end to end: real sign-in, real memberships, real database. Two
 * institutions exist in every test, so each one doubles as a check that they stay apart.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class OrganizationApiIT {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	private Institution a;

	private Institution b;

	@BeforeEach
	void twoActiveInstitutions() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
	}

	private static String departments(Institution institution) {
		return "/api/v1/institutions/" + institution.id() + "/departments";
	}

	private static String locations(Institution institution) {
		return "/api/v1/institutions/" + institution.id() + "/locations";
	}

	private ResultActions as(MockHttpSession session, MockHttpServletRequestBuilder request) throws Exception {
		return this.mockMvc.perform(request.session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	private ResultActions asAdminOf(Institution institution, MockHttpServletRequestBuilder request) throws Exception {
		return as(institution.administrator().session(), request);
	}

	private String createDepartment(Institution institution, String code, String name) throws Exception {
		String response = asAdminOf(institution,
				post(departments(institution)).content("{\"code\": \"%s\", \"name\": \"%s\"}".formatted(code, name)))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(response, "$.id");
	}

	private String createLocation(Institution institution, String code, String name, String type) throws Exception {
		String response = asAdminOf(institution, post(locations(institution))
			.content("{\"code\": \"%s\", \"name\": \"%s\", \"type\": \"%s\"}".formatted(code, name, type)))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(response, "$.id");
	}

	/** A member of the institution who may look but not change. */
	private MockHttpSession staffOf(Institution institution) throws Exception {
		String email = TestData.insertAccount(this.jdbcTemplate, this.passwordEncoder, true);
		TestData.insertActiveMember(this.jdbcTemplate, this.transactionTemplate, institution.id(), email, "STAFF");
		return TestSessions.signIn(this.mockMvc, email, TestData.USER_PASSWORD);
	}

	// --- departments ------------------------------------------------------------------------

	@Test
	void anAdministratorManagesTheirInstitutionsDepartments() throws Exception {
		String created = asAdminOf(this.a, post(departments(this.a)).content("""
				{"code": "it", "name": "Information Technology", "nameSi": "තොරතුරු තාක්ෂණ", "nameTa": "தகவல் தொழில்நுட்பம்"}
				"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.code").value("IT"))
			.andExpect(jsonPath("$.nameSi").value("තොරතුරු තාක්ෂණ"))
			.andExpect(jsonPath("$.nameTa").value("தகவல் தொழில்நுட்பம்"))
			.andExpect(jsonPath("$.active").value(true))
			.andExpect(jsonPath("$.version").value(0))
			.andReturn()
			.getResponse()
			.getContentAsString();
		String id = JsonPath.read(created, "$.id");
		String department = departments(this.a) + "/" + id;

		asAdminOf(this.a, get(department)).andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Information Technology"));

		asAdminOf(this.a, put(department).content("{\"code\": \"ICT\", \"name\": \"ICT Division\", \"version\": 0}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.code").value("ICT"))
			.andExpect(jsonPath("$.name").value("ICT Division"))
			// Names left out of a replacement are cleared.
			.andExpect(jsonPath("$.nameSi").doesNotExist())
			.andExpect(jsonPath("$.version").value(1));

		asAdminOf(this.a, post(department + "/deactivate")).andExpect(status().isOk())
			.andExpect(jsonPath("$.active").value(false));
		asAdminOf(this.a, post(department + "/deactivate")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("department.already-inactive"));
		asAdminOf(this.a, post(department + "/reactivate")).andExpect(status().isOk())
			.andExpect(jsonPath("$.active").value(true));

		// The record belongs to institution A and names the administrator who made it.
		Map<String, Object> row = TestData.inInstitution(this.transactionTemplate, this.a.id(),
				() -> this.jdbcTemplate.queryForMap("SELECT institution_id, created_by FROM department WHERE id = ?",
						UUID.fromString(id)));
		assertThat(row).containsEntry("institution_id", this.a.id())
			.containsEntry("created_by", TestData.userId(this.jdbcTemplate, this.a.administrator().email()));
	}

	@Test
	void aCodeIsUniqueWithinAnInstitutionButFreeToUseInAnother() throws Exception {
		createDepartment(this.a, "FINANCE", "Finance");

		asAdminOf(this.a, post(departments(this.a)).content("{\"code\": \"finance\", \"name\": \"Finance again\"}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("department.code-already-exists"));

		// Institution B has its own Finance department; the two never collide.
		createDepartment(this.b, "FINANCE", "Finance");
	}

	@Test
	void aDepartmentCannotBeRenamedToACodeThatIsTaken() throws Exception {
		createDepartment(this.a, "HR", "Human Resources");
		String id = createDepartment(this.a, "ADMIN", "Administration");

		asAdminOf(this.a,
				put(departments(this.a) + "/" + id).content("{\"code\": \"HR\", \"name\": \"Administration\", \"version\": 0}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("department.code-already-exists"));
	}

	@Test
	void anUpdateBasedOnAnOutOfDateCopyIsRefused() throws Exception {
		String department = departments(this.a) + "/" + createDepartment(this.a, "IT", "IT");
		String update = "{\"code\": \"IT\", \"name\": \"%s\", \"version\": 0}";

		asAdminOf(this.a, put(department).content(update.formatted("First editor"))).andExpect(status().isOk());
		asAdminOf(this.a, put(department).content(update.formatted("Second editor"))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("department.stale-version"));
		asAdminOf(this.a, get(department)).andExpect(jsonPath("$.name").value("First editor"));
	}

	@Test
	void departmentsCanBeListedSearchedAndFiltered() throws Exception {
		createDepartment(this.a, "IT", "Information Technology");
		createDepartment(this.a, "FIN", "Finance");
		String retired = createDepartment(this.a, "OLD", "Typing Pool");
		asAdminOf(this.a, post(departments(this.a) + "/" + retired + "/deactivate")).andExpect(status().isOk());
		createDepartment(this.b, "OTHER", "Belongs to B");

		asAdminOf(this.a, get(departments(this.a))).andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].code", contains("FIN", "IT", "OLD")))
			.andExpect(jsonPath("$.page.totalElements").value(3));
		asAdminOf(this.a, get(departments(this.a)).param("active", "true"))
			.andExpect(jsonPath("$.content[*].code", contains("FIN", "IT")));
		asAdminOf(this.a, get(departments(this.a)).param("active", "false"))
			.andExpect(jsonPath("$.content[*].code", contains("OLD")));
		asAdminOf(this.a, get(departments(this.a)).param("q", "techno"))
			.andExpect(jsonPath("$.content[*].code", contains("IT")));
		asAdminOf(this.a, get(departments(this.a)).param("sort", "code,desc").param("size", "2"))
			.andExpect(jsonPath("$.content[*].code", contains("OLD", "IT")))
			.andExpect(jsonPath("$.page.totalPages").value(2));
		asAdminOf(this.a, get(departments(this.a)).param("sort", "createdBy")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
	}

	// --- locations --------------------------------------------------------------------------

	@Test
	void anAdministratorManagesTheirInstitutionsLocations() throws Exception {
		String created = asAdminOf(this.a, post(locations(this.a)).content("""
				{"code": "centre-polonnaruwa", "name": "Polonnaruwa Rehabilitation Centre", "type": "CENTRE",
				 "nameSi": "පොළොන්නරුව පුනරුත්ථාපන මධ්‍යස්ථානය", "address": "Polonnaruwa", "district": "Polonnaruwa",
				 "contactPhone": "027 2 222 222"}
				"""))
			.andExpect(status().isCreated())
			.andExpect(header().exists("Location"))
			.andExpect(jsonPath("$.code").value("CENTRE-POLONNARUWA"))
			.andExpect(jsonPath("$.type").value("CENTRE"))
			.andExpect(jsonPath("$.district").value("Polonnaruwa"))
			.andExpect(jsonPath("$.nameSi").value("පොළොන්නරුව පුනරුත්ථාපන මධ්‍යස්ථානය"))
			.andReturn()
			.getResponse()
			.getContentAsString();
		String location = locations(this.a) + "/" + JsonPath.<String>read(created, "$.id");
		createLocation(this.a, "HQ", "Head Office", "HEAD_OFFICE");

		asAdminOf(this.a, put(location).content("""
				{"code": "CENTRE-POLONNARUWA", "name": "Polonnaruwa Centre", "type": "CENTRE", "district": "Polonnaruwa",
				 "version": 0}
				""")).andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Polonnaruwa Centre"))
			.andExpect(jsonPath("$.contactPhone").doesNotExist())
			.andExpect(jsonPath("$.version").value(1));
		asAdminOf(this.a, put(location).content("""
				{"code": "HQ", "name": "Polonnaruwa Centre", "type": "CENTRE", "version": 1}
				""")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("location.code-already-exists"));

		asAdminOf(this.a, post(location + "/deactivate")).andExpect(jsonPath("$.active").value(false));
		asAdminOf(this.a, get(locations(this.a)).param("active", "true"))
			.andExpect(jsonPath("$.content[*].code", contains("HQ")));
		asAdminOf(this.a, post(location + "/reactivate")).andExpect(jsonPath("$.active").value(true));
		asAdminOf(this.a, post(location + "/reactivate")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("location.already-active"));
	}

	// --- who may do what --------------------------------------------------------------------

	@Test
	void ordinaryStaffCanLookButNotChange() throws Exception {
		String id = createDepartment(this.a, "IT", "Information Technology");
		MockHttpSession staff = staffOf(this.a);

		as(staff, get(departments(this.a))).andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(1)));
		as(staff, get(departments(this.a) + "/" + id)).andExpect(status().isOk());
		as(staff, get(locations(this.a))).andExpect(status().isOk());

		as(staff, post(departments(this.a)).content("{\"code\": \"HR\", \"name\": \"Human Resources\"}"))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.forbidden"));
		as(staff, put(departments(this.a) + "/" + id).content("{\"code\": \"IT\", \"name\": \"Mine now\", \"version\": 0}"))
			.andExpect(status().isForbidden());
		as(staff, post(departments(this.a) + "/" + id + "/deactivate")).andExpect(status().isForbidden());
		as(staff, post(locations(this.a)).content("{\"code\": \"HQ\", \"name\": \"Head Office\", \"type\": \"HEAD_OFFICE\"}"))
			.andExpect(status().isForbidden());

		asAdminOf(this.a, get(departments(this.a) + "/" + id)).andExpect(jsonPath("$.name")
			.value("Information Technology"));
	}

	// --- institutions stay apart ------------------------------------------------------------

	@Test
	void anInstitutionNeverSeesAnotherInstitutionsDepartmentsOrLocations() throws Exception {
		createDepartment(this.a, "IT", "A's IT department");
		createLocation(this.a, "HQ", "A's head office", "HEAD_OFFICE");
		createDepartment(this.b, "IT", "B's IT department");

		asAdminOf(this.b, get(departments(this.b))).andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].name").value("B's IT department"));
		asAdminOf(this.b, get(locations(this.b))).andExpect(jsonPath("$.content", hasSize(0)));
	}

	/**
	 * Institution B's administrator knows the id of one of A's departments. Whichever way they
	 * try to use it, the answer is "not found".
	 */
	@Test
	void anotherInstitutionsRecordCannotBeReachedEvenWithItsId() throws Exception {
		String id = createDepartment(this.a, "IT", "A's IT department");
		String locationId = createLocation(this.a, "HQ", "A's head office", "HEAD_OFFICE");
		String update = "{\"code\": \"IT\", \"name\": \"Taken over\", \"version\": 0}";

		// Through their own institution's address: the record is not in their institution.
		asAdminOf(this.b, get(departments(this.b) + "/" + id)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("department.not-found"));
		asAdminOf(this.b, put(departments(this.b) + "/" + id).content(update)).andExpect(status().isNotFound());
		asAdminOf(this.b, post(departments(this.b) + "/" + id + "/deactivate")).andExpect(status().isNotFound());
		asAdminOf(this.b, get(locations(this.b) + "/" + locationId)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("location.not-found"));

		// Through institution A's address: they are not a member, so A does not exist for them.
		asAdminOf(this.b, get(departments(this.a) + "/" + id)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		asAdminOf(this.b, get(departments(this.a))).andExpect(status().isNotFound());
		asAdminOf(this.b, put(departments(this.a) + "/" + id).content(update)).andExpect(status().isNotFound());
		asAdminOf(this.b, post(departments(this.a)).content("{\"code\": \"SPY\", \"name\": \"Planted\"}"))
			.andExpect(status().isNotFound());

		// Nothing changed, and nothing was planted.
		asAdminOf(this.a, get(departments(this.a))).andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].name").value("A's IT department"))
			.andExpect(jsonPath("$.content[0].active").value(true));
	}

	@Test
	void outsidersGetNothing() throws Exception {
		createDepartment(this.a, "IT", "Information Technology");
		String outsider = TestData.insertAccount(this.jdbcTemplate, this.passwordEncoder, true);

		this.mockMvc.perform(get(departments(this.a))).andExpect(status().isUnauthorized());
		as(TestSessions.signIn(this.mockMvc, outsider, TestData.USER_PASSWORD), get(departments(this.a)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(TestSessions.signInAsAdmin(this.mockMvc), get(departments(this.a))).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("institution.platform-administrator-not-allowed"));
	}

	/** The database itself keeps the tables apart, whatever the application does. */
	@Test
	void theDatabaseKeepsDepartmentsAndLocationsApartForPlainSql() throws Exception {
		createDepartment(this.a, "IT", "A's IT department");
		createLocation(this.a, "HQ", "A's head office", "HEAD_OFFICE");
		createDepartment(this.b, "FIN", "B's finance department");

		List<String> departmentsSeenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForList("SELECT code FROM department", String.class));
		Long locationsSeenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM location", Long.class));
		Integer changedByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.update("UPDATE department SET name = 'Taken over'"));
		Long seenByNobody = this.transactionTemplate.execute(
				(status) -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM department", Long.class));

		assertThat(departmentsSeenByB).containsExactly("FIN");
		assertThat(locationsSeenByB).isZero();
		// B's blanket update touched only B's own row.
		assertThat(changedByB).isEqualTo(1);
		assertThat(seenByNobody).isZero();
		asAdminOf(this.a, get(departments(this.a))).andExpect(jsonPath("$.content[0].name").value("A's IT department"));
	}

}
