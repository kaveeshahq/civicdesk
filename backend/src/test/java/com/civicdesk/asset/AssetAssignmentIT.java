package com.civicdesk.asset;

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
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Who holds an asset, where it is kept, what it is used for and how it leaves the institution,
 * end to end: the application and its real database. Covers the history each of these leaves,
 * what staff and Department Managers are shown of the equipment they hold, who may do what, and
 * that none of it reaches across institutions.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class AssetAssignmentIT {

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Colombo"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private Institution a;

	private Institution b;

	private JoinedMember officer;

	private JoinedMember sunil;

	private String headOffice;

	private String polonnaruwa;

	private String finance;

	private String administration;

	@BeforeEach
	void twoInstitutionsAnItOfficerAClerkAndWhereTheyWork() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		this.headOffice = location(this.a, "HO", "Head Office");
		this.polonnaruwa = location(this.a, "POL", "Polonnaruwa Rehabilitation Centre");
		this.finance = department(this.a, "FIN", "Finance Division");
		this.administration = department(this.a, "ADM", "Administration Division");
		this.sunil = join(this.a, "Sunil Fernando", this.finance, "STAFF");
	}

	private static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	private static String assets(Institution institution) {
		return base(institution) + "/assets";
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

	private String location(Institution institution, String code, String name) throws Exception {
		return id(asAdminOf(institution, post(base(institution) + "/locations")
			.content("{\"code\": \"%s\", \"name\": \"%s\", \"type\": \"CENTRE\"}".formatted(code, name))));
	}

	private String department(Institution institution, String code, String name) throws Exception {
		return id(asAdminOf(institution, post(base(institution) + "/departments")
			.content("{\"code\": \"%s\", \"name\": \"%s\"}".formatted(code, name))));
	}

	private static String quoted(String value) {
		return (value != null) ? "\"" + value + "\"" : "null";
	}

	/** Someone who joins the institution under their own name, placed in a department if one is given. */
	private JoinedMember join(Institution institution, String name, String departmentId, String... roles)
			throws Exception {
		String email = TestInstitutions.uniqueEmail();
		String invited = asAdminOf(institution, post(base(institution) + "/members/invitations").content("""
				{"email": "%s", "displayName": "%s", "roles": [%s], "departmentId": %s, "locationId": null}
				""".formatted(email, name, "\"" + String.join("\", \"", roles) + "\"", quoted(departmentId))))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		TestInstitutions.accept(this.mockMvc, JsonPath.read(invited, "$.token"), TestInstitutions.MEMBER_PASSWORD)
			.andExpect(status().isOk());
		return new JoinedMember(UUID.fromString(JsonPath.read(invited, "$.membershipId")), email,
				TestSessions.signIn(this.mockMvc, email, TestInstitutions.MEMBER_PASSWORD));
	}

	/** Enters an asset at Head Office, in store and in good condition, and returns its address. */
	private String registered(String description) throws Exception {
		return registered(description, null);
	}

	private String registered(String description, String extra) throws Exception {
		return assets(this.a) + "/"
				+ id(asOfficer(post(assets(this.a)).content("{\"category\": \"OTHER\", \"description\": \"%s\","
						.formatted(description) + " \"locationId\": \"%s\"%s}".formatted(this.headOffice,
								(extra != null) ? ", " + extra : ""))));
	}

	private static String toMember(JoinedMember member, String departmentId, LocalDate on) {
		return "{\"holderMembershipId\": \"%s\", \"departmentId\": %s, \"assignedOn\": %s}"
			.formatted(member.membershipId(), quoted(departmentId), quoted((on != null) ? on.toString() : null));
	}

	private static String toDepartment(String departmentId, LocalDate on) {
		return "{\"departmentId\": \"%s\", \"assignedOn\": %s}".formatted(departmentId,
				quoted((on != null) ? on.toString() : null));
	}

	private ResultActions assign(String url, String body) throws Exception {
		return asOfficer(put(url + "/assignment").content(body));
	}

	private ResultActions unassign(String url, String body) throws Exception {
		return asOfficer(post(url + "/unassign").content(body));
	}

	private static String disposal(LocalDate on) {
		return """
				{"disposedOn": "%s", "method": "CONDEMNED", "reason": "  Beyond economical repair. ",
				 "reference": "BOS/2026/14"}
				""".formatted(on);
	}

	// --- giving an asset to someone ----------------------------------------------------------

	@Test
	void anAssetIsGivenToAMemberOfStaffInTheirDepartment() throws Exception {
		String url = registered("Dell Latitude 5420");
		LocalDate given = TODAY.minusDays(3);

		assign(url, """
				{"holderMembershipId": "%s", "departmentId": "%s", "assignedOn": "%s",
				 "note": "  For the new accounts clerk. "}
				""".formatted(this.sunil.membershipId(), this.finance, given)).andExpect(status().isOk())
			// What was waiting in store is now in use.
			.andExpect(jsonPath("$.status").value("IN_USE"))
			.andExpect(jsonPath("$.assignment.id").isNotEmpty())
			.andExpect(jsonPath("$.assignment.holder.membershipId").value(this.sunil.membershipId().toString()))
			.andExpect(jsonPath("$.assignment.holder.name").value("Sunil Fernando"))
			.andExpect(jsonPath("$.assignment.department.id").value(this.finance))
			.andExpect(jsonPath("$.assignment.department.code").value("FIN"))
			.andExpect(jsonPath("$.assignment.department.name").value("Finance Division"))
			.andExpect(jsonPath("$.assignment.assignedOn").value(given.toString()))
			.andExpect(jsonPath("$.assignment.assignedBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.assignment.note").value("For the new accounts clerk."))
			.andExpect(jsonPath("$.assignment.endedOn").doesNotExist())
			.andExpect(jsonPath("$.assignment.endedBy").doesNotExist())
			.andExpect(jsonPath("$.disposal").doesNotExist());

		asOfficer(get(url)).andExpect(jsonPath("$.assignment.holder.name").value("Sunil Fernando"))
			.andExpect(jsonPath("$.status").value("IN_USE"));
		asOfficer(get(assets(this.a))).andExpect(jsonPath("$.content[0].assignment.holder.name").value("Sunil Fernando"));
		asOfficer(get(url + "/assignments")).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].holder.name").value("Sunil Fernando"))
			.andExpect(jsonPath("$[0].assignedOn").value(given.toString()))
			.andExpect(jsonPath("$[0].endedOn").doesNotExist());
		asOfficer(get(url + "/history")).andExpect(jsonPath("$.content[*].type", contains("REGISTERED", "ASSIGNED")))
			.andExpect(jsonPath("$.content[1].actor.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.content[1].note")
				.value("To Sunil Fernando (Finance Division) from " + given + ". For the new accounts clerk."));
	}

	@Test
	void aPersonWithoutAnAccountOrADepartmentAloneCanHoldAnAsset() throws Exception {
		String radio = registered("Network switch for the gate house");
		String printer = registered("HP LaserJet Pro M404");

		assign(radio, "{\"holderName\": \"  K. Perera (gate house)  \"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.assignment.holder.membershipId").doesNotExist())
			.andExpect(jsonPath("$.assignment.holder.name").value("K. Perera (gate house)"))
			.andExpect(jsonPath("$.assignment.department").doesNotExist())
			// The day was not said, so it is today.
			.andExpect(jsonPath("$.assignment.assignedOn").value(TODAY.toString()))
			.andExpect(jsonPath("$.assignment.note").doesNotExist());
		assign(printer, toDepartment(this.finance, null)).andExpect(status().isOk())
			.andExpect(jsonPath("$.assignment.holder").doesNotExist())
			.andExpect(jsonPath("$.assignment.department.name").value("Finance Division"));

		asOfficer(get(radio + "/history"))
			.andExpect(jsonPath("$.content[1].note").value("To K. Perera (gate house) from " + TODAY));
		asOfficer(get(printer + "/history"))
			.andExpect(jsonPath("$.content[1].note").value("To Finance Division from " + TODAY));
	}

	@Test
	void whoAnAssetIsGivenToMustBeSaidProperly() throws Exception {
		String url = registered("A laptop nobody gets");
		JoinedMember suspended = join(this.a, "Gone Away", null, "STAFF");
		asAdminOf(this.a, post(base(this.a) + "/members/" + suspended.membershipId() + "/suspend"))
			.andExpect(status().isOk());
		String closed = department(this.a, "OLD", "Closed Division");
		asAdminOf(this.a, post(base(this.a) + "/departments/" + closed + "/deactivate")).andExpect(status().isOk());

		assign(url, "{}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("asset.holder-required"));
		assign(url, "{\"holderName\": \"   \", \"note\": \"Somebody\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("asset.holder-required"));
		assign(url, "{\"holderMembershipId\": \"%s\", \"holderName\": \"Sunil Fernando\"}"
			.formatted(this.sunil.membershipId())).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("asset.holder-ambiguous"));
		assign(url, "{\"holderMembershipId\": \"%s\"}".formatted(UUID.randomUUID())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("membership.not-found"));
		assign(url, "{\"departmentId\": \"%s\"}".formatted(UUID.randomUUID())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("department.not-found"));
		assign(url, toMember(suspended, null, null)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.holder-not-active"));
		assign(url, toDepartment(closed, null)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("department.inactive"));
		assign(url, toMember(this.sunil, null, TODAY.plusDays(1))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("asset.date-in-future"));
		assign(url, "{\"holderName\": \"%s\"}".formatted("x".repeat(201))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		assign(url, "{\"holderName\": \"K. Perera\", \"note\": \"%s\"}".formatted("x".repeat(501)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		assign(url, "{\"holderMembershipId\": \"not-an-id\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));

		// Nothing came of any of it.
		asOfficer(get(url)).andExpect(jsonPath("$.status").value("IN_STORE"))
			.andExpect(jsonPath("$.assignment").doesNotExist());
		asOfficer(get(url + "/assignments")).andExpect(jsonPath("$", hasSize(0)));
		asOfficer(get(url + "/history")).andExpect(jsonPath("$.content[*].type", contains("REGISTERED")));
	}

	@Test
	void passingAnAssetOnEndsThePeriodBeforeAndKeepsItOnRecord() throws Exception {
		String url = registered("Dell Latitude 5420");
		JoinedMember nimal = join(this.a, "Nimal Silva", this.administration, "STAFF");
		LocalDate first = TODAY.minusDays(10);
		LocalDate second = TODAY.minusDays(2);
		assign(url, toMember(this.sunil, this.finance, first)).andExpect(status().isOk());

		// It cannot have been passed on before the one who has it was given it.
		assign(url, toMember(nimal, this.administration, first.minusDays(1))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.ended-before-assigned"));
		asOfficer(get(url)).andExpect(jsonPath("$.assignment.holder.name").value("Sunil Fernando"));

		assign(url, toMember(nimal, this.administration, second)).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("IN_USE"))
			.andExpect(jsonPath("$.assignment.holder.name").value("Nimal Silva"))
			.andExpect(jsonPath("$.assignment.department.code").value("ADM"));

		asOfficer(get(url + "/assignments")).andExpect(jsonPath("$", hasSize(2)))
			.andExpect(jsonPath("$[0].holder.name").value("Nimal Silva"))
			.andExpect(jsonPath("$[0].assignedOn").value(second.toString()))
			.andExpect(jsonPath("$[0].endedOn").doesNotExist())
			.andExpect(jsonPath("$[1].holder.name").value("Sunil Fernando"))
			.andExpect(jsonPath("$[1].department.code").value("FIN"))
			.andExpect(jsonPath("$[1].assignedOn").value(first.toString()))
			.andExpect(jsonPath("$[1].endedOn").value(second.toString()))
			.andExpect(jsonPath("$[1].endedBy.membershipId").value(this.officer.membershipId().toString()));
		asOfficer(get(url + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("REGISTERED", "ASSIGNED", "ASSIGNED")))
			.andExpect(jsonPath("$.content[2].note").value("To Nimal Silva (Administration Division) from " + second
					+ ", taken over from Sunil Fernando (Finance Division)"));

		// Saying again who has it changes nothing and records nothing, whatever day is given.
		assign(url, toMember(nimal, this.administration, TODAY)).andExpect(status().isOk())
			.andExpect(jsonPath("$.assignment.assignedOn").value(second.toString()));
		asOfficer(get(url + "/assignments")).andExpect(jsonPath("$", hasSize(2)));
		asOfficer(get(url + "/history")).andExpect(jsonPath("$.content", hasSize(3)));
	}

	/** Someone who has left may go on holding what they have; only a newly chosen holder is checked. */
	@Test
	void onlyANewlyChosenHolderMustStillWorkHere() throws Exception {
		String url = registered("Dell Latitude 5420");
		JoinedMember nimal = join(this.a, "Nimal Silva", null, "STAFF");
		assign(url, toMember(nimal, null, TODAY)).andExpect(status().isOk());
		asAdminOf(this.a, post(base(this.a) + "/members/" + nimal.membershipId() + "/suspend"))
			.andExpect(status().isOk());

		// The register can still say which department their laptop is with.
		assign(url, toMember(nimal, this.finance, TODAY)).andExpect(status().isOk())
			.andExpect(jsonPath("$.assignment.holder.name").value("Nimal Silva"))
			.andExpect(jsonPath("$.assignment.department.code").value("FIN"));
		asOfficer(get(url + "/assignments")).andExpect(jsonPath("$", hasSize(2)));

		// But nothing else is given to them.
		assign(registered("A second laptop"), toMember(nimal, null, TODAY)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.holder-not-active"));
	}

	// --- taking it back ----------------------------------------------------------------------

	@Test
	void takingAnAssetBackPutsItInStore() throws Exception {
		String url = registered("Dell Latitude 5420");
		LocalDate given = TODAY.minusDays(5);
		LocalDate back = TODAY.minusDays(1);

		unassign(url, "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("asset.not-assigned"));
		assign(url, toMember(this.sunil, null, given)).andExpect(status().isOk());
		unassign(url, "{\"endedOn\": \"%s\"}".formatted(given.minusDays(1))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.ended-before-assigned"));
		unassign(url, "{\"endedOn\": \"%s\"}".formatted(TODAY.plusDays(1))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("asset.date-in-future"));
		unassign(url, "{\"note\": \"%s\"}".formatted("x".repeat(501))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(get(url)).andExpect(jsonPath("$.assignment.holder.name").value("Sunil Fernando"));

		unassign(url, "{\"endedOn\": \"%s\", \"note\": \"Transferred to Kandy\"}".formatted(back))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("IN_STORE"))
			.andExpect(jsonPath("$.assignment").doesNotExist());

		asOfficer(get(url + "/assignments")).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].holder.name").value("Sunil Fernando"))
			.andExpect(jsonPath("$[0].endedOn").value(back.toString()))
			.andExpect(jsonPath("$[0].endedBy.membershipId").value(this.officer.membershipId().toString()));
		asOfficer(get(url + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("REGISTERED", "ASSIGNED", "UNASSIGNED")))
			.andExpect(jsonPath("$.content[2].note").value("From Sunil Fernando on " + back + ". Transferred to Kandy"));
		unassign(url, "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("asset.not-assigned"));

		// It can be given out again, and taken back without saying when: that is today.
		assign(url, toDepartment(this.finance, null)).andExpect(status().isOk());
		unassign(url, "{}").andExpect(status().isOk());
		asOfficer(get(url + "/assignments")).andExpect(jsonPath("$", hasSize(2)))
			.andExpect(jsonPath("$[0].endedOn").value(TODAY.toString()));
	}

	@Test
	void anAssetUnderRepairStaysUnderRepairWhoeverItBelongsTo() throws Exception {
		String url = registered("A laptop with a broken hinge", "\"status\": \"UNDER_REPAIR\"");

		assign(url, toMember(this.sunil, null, null)).andExpect(jsonPath("$.status").value("UNDER_REPAIR"));
		unassign(url, "{}").andExpect(jsonPath("$.status").value("UNDER_REPAIR"));
	}

	// --- where it is kept --------------------------------------------------------------------

	@Test
	void anAssetIsMovedAndItsHistorySaysFromWhereToWhere() throws Exception {
		String url = registered("HP LaserJet Pro M404");
		String closed = location(this.a, "OLD", "Closed Centre");
		asAdminOf(this.a, post(base(this.a) + "/locations/" + closed + "/deactivate")).andExpect(status().isOk());
		String officeOfB = location(this.b, "HO", "B's office");

		asOfficer(put(url + "/location")
			.content("{\"locationId\": \"%s\", \"note\": \" Sent with the monthly lorry \"}".formatted(this.polonnaruwa)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.location.id").value(this.polonnaruwa))
			.andExpect(jsonPath("$.location.code").value("POL"))
			// Moving it says nothing about who uses it.
			.andExpect(jsonPath("$.status").value("IN_STORE"));
		// Saying where it already is changes nothing and records nothing.
		asOfficer(put(url + "/location").content("{\"locationId\": \"%s\"}".formatted(this.polonnaruwa)))
			.andExpect(status().isOk());

		asOfficer(put(url + "/location").content("{\"note\": \"Somewhere\"}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(put(url + "/location").content("{\"locationId\": \"%s\"}".formatted(UUID.randomUUID())))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("location.not-found"));
		asOfficer(put(url + "/location").content("{\"locationId\": \"%s\"}".formatted(officeOfB)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("location.not-found"));
		asOfficer(put(url + "/location").content("{\"locationId\": \"%s\"}".formatted(closed)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("location.inactive"));

		asOfficer(get(url)).andExpect(jsonPath("$.location.code").value("POL"));
		asOfficer(get(url + "/history")).andExpect(jsonPath("$.content[*].type", contains("REGISTERED", "MOVED")))
			.andExpect(jsonPath("$.content[1].note")
				.value("Head Office → Polonnaruwa Rehabilitation Centre. Sent with the monthly lorry"));
		asOfficer(get(assets(this.a)).param("locationId", this.polonnaruwa)).andExpect(jsonPath("$.content", hasSize(1)));
	}

	// --- what it is used for and the state it is in ------------------------------------------

	@Test
	void statusAndConditionAreSaidOnTheirOwnAndLeaveTheirMark() throws Exception {
		String url = registered("Dell OptiPlex 3080");

		asOfficer(put(url + "/status").content("{\"status\": \"UNDER_REPAIR\", \"note\": \"Power supply failed\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("UNDER_REPAIR"))
			.andExpect(jsonPath("$.condition").value("GOOD"));
		asOfficer(put(url + "/condition").content("{\"condition\": \"NOT_WORKING\"}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.condition").value("NOT_WORKING"))
			.andExpect(jsonPath("$.status").value("UNDER_REPAIR"));
		// Saying what it already is changes nothing and records nothing.
		asOfficer(put(url + "/status").content("{\"status\": \"UNDER_REPAIR\"}")).andExpect(status().isOk());
		asOfficer(put(url + "/condition").content("{\"condition\": \"NOT_WORKING\"}")).andExpect(status().isOk());
		// In use without anybody's name on it: a shared printer, a server.
		asOfficer(put(url + "/status").content("{\"status\": \"IN_USE\"}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("IN_USE"))
			.andExpect(jsonPath("$.assignment").doesNotExist());

		asOfficer(get(url + "/history"))
			.andExpect(jsonPath("$.content[*].type",
					contains("REGISTERED", "STATUS_CHANGED", "CONDITION_CHANGED", "STATUS_CHANGED")))
			.andExpect(jsonPath("$.content[1].note").value("In store → Under repair. Power supply failed"))
			.andExpect(jsonPath("$.content[2].note").value("Good → Not working"))
			.andExpect(jsonPath("$.content[3].note").value("Under repair → In use"));
	}

	@Test
	void aStatusOrConditionNobodyKnowsIsRefused() throws Exception {
		String url = registered("Dell OptiPlex 3080");
		assign(url, toMember(this.sunil, null, null)).andExpect(status().isOk());

		// Leaving for good and being a mistake have their own requests, with their own questions.
		for (String closed : new String[] { "DISPOSED", "WITHDRAWN" }) {
			asOfficer(put(url + "/status").content("{\"status\": \"%s\"}".formatted(closed)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("asset.status-invalid"));
		}
		asOfficer(put(url + "/status").content("{\"status\": \"LOST\"}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));
		asOfficer(put(url + "/status").content("{}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(put(url + "/condition").content("{\"condition\": \"SHINY\"}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));
		asOfficer(put(url + "/condition").content("{}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		// What Sunil has on his desk is not in the store.
		asOfficer(put(url + "/status").content("{\"status\": \"IN_STORE\"}")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.assigned"));

		asOfficer(get(url)).andExpect(jsonPath("$.status").value("IN_USE"))
			.andExpect(jsonPath("$.condition").value("GOOD"));
		// While he waits for it to be repaired, it is still his.
		asOfficer(put(url + "/status").content("{\"status\": \"UNDER_REPAIR\"}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.assignment.holder.name").value("Sunil Fernando"));
	}

	// --- leaving the institution -------------------------------------------------------------

	@Test
	void aDisposedAssetLeavesForGoodButStaysOnRecord() throws Exception {
		String url = registered("Dell OptiPlex 3080",
				"\"inventoryNumber\": \"BOR/INV/2021/0456\", \"purchasedOn\": \"2021-03-15\"");
		LocalDate given = TODAY.minusDays(5);
		LocalDate left = TODAY.minusDays(1);
		assign(url, toMember(this.sunil, this.finance, given)).andExpect(status().isOk());

		asOfficer(post(url + "/dispose").content(disposal(left))).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DISPOSED"))
			.andExpect(jsonPath("$.disposal.disposedOn").value(left.toString()))
			.andExpect(jsonPath("$.disposal.method").value("CONDEMNED"))
			.andExpect(jsonPath("$.disposal.reason").value("Beyond economical repair."))
			.andExpect(jsonPath("$.disposal.reference").value("BOS/2026/14"))
			// Nobody holds what is gone.
			.andExpect(jsonPath("$.assignment").doesNotExist())
			.andExpect(jsonPath("$.inventoryNumber").value("BOR/INV/2021/0456"))
			.andExpect(jsonPath("$.withdrawnReason").doesNotExist());

		asOfficer(get(url + "/assignments")).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].endedOn").value(left.toString()))
			.andExpect(jsonPath("$[0].endedBy.membershipId").value(this.officer.membershipId().toString()));
		asOfficer(get(url + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("REGISTERED", "ASSIGNED", "DISPOSED")))
			.andExpect(jsonPath("$.content[2].note")
				.value("Condemned on " + left + ". Beyond economical repair. (BOS/2026/14)"));
		asOfficer(get(assets(this.a)).param("status", "DISPOSED")).andExpect(jsonPath("$.content", hasSize(1)));
		asOfficer(get(assets(this.a)).param("assigned", "true")).andExpect(jsonPath("$.content", hasSize(0)));

		// Its entry can no longer change in any way.
		int version = JsonPath.read(asOfficer(get(url)).andReturn().getResponse().getContentAsString(), "$.version");
		String[][] attempts = {
				{ "PUT", "", "{\"category\": \"OTHER\", \"description\": \"Changed\", \"version\": %d}".formatted(version) },
				{ "PUT", "/assignment", toMember(this.sunil, null, null) }, { "POST", "/unassign", "{}" },
				{ "PUT", "/location", "{\"locationId\": \"%s\"}".formatted(this.polonnaruwa) },
				{ "PUT", "/status", "{\"status\": \"IN_STORE\"}" }, { "PUT", "/condition", "{\"condition\": \"POOR\"}" },
				{ "POST", "/dispose", disposal(TODAY) }, { "POST", "/withdraw", "{\"reason\": \"A mistake after all\"}" } };
		for (String[] attempt : attempts) {
			asOfficer(("PUT".equals(attempt[0]) ? put(url + attempt[1]) : post(url + attempt[1])).content(attempt[2]))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("asset.disposed"));
		}
		asOfficer(get(url + "/history")).andExpect(jsonPath("$.content", hasSize(3)));
		// The number in the inventory book still names this piece of equipment and no other.
		asOfficer(post(assets(this.a)).content("{\"category\": \"OTHER\", \"description\": \"Replacement\","
				+ " \"locationId\": \"%s\", \"inventoryNumber\": \"bor/inv/2021/0456\"}".formatted(this.headOffice)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.inventory-number-taken"));
	}

	@Test
	void aDisposalMustSayWhenHowAndWhyAndFitTheRestOfTheRecord() throws Exception {
		String url = registered("Dell OptiPlex 3080", "\"purchasedOn\": \"%s\"".formatted(TODAY.minusDays(30)));
		assign(url, toMember(this.sunil, null, TODAY.minusDays(5))).andExpect(status().isOk());

		for (String incomplete : new String[] { "{\"method\": \"SOLD\", \"reason\": \"Auctioned\"}",
				"{\"disposedOn\": \"%s\", \"reason\": \"Auctioned\"}".formatted(TODAY),
				"{\"disposedOn\": \"%s\", \"method\": \"SOLD\"}".formatted(TODAY),
				"{\"disposedOn\": \"%s\", \"method\": \"SOLD\", \"reason\": \"   \"}".formatted(TODAY),
				"{\"disposedOn\": \"%s\", \"method\": \"SOLD\", \"reason\": \"%s\"}".formatted(TODAY, "x".repeat(501)),
				"{\"disposedOn\": \"%s\", \"method\": \"SOLD\", \"reason\": \"Auctioned\", \"reference\": \"%s\"}"
					.formatted(TODAY, "x".repeat(101)) }) {
			asOfficer(post(url + "/dispose").content(incomplete)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("validation.failed"));
		}
		asOfficer(post(url + "/dispose")
			.content("{\"disposedOn\": \"%s\", \"method\": \"BURNT\", \"reason\": \"Fire\"}".formatted(TODAY)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));
		asOfficer(post(url + "/dispose").content(disposal(TODAY.plusDays(1)))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("asset.date-in-future"));
		asOfficer(post(url + "/dispose").content(disposal(TODAY.minusDays(31)))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.disposed-before-purchase"));
		// It cannot have left while the register says it was being given to Sunil days later.
		asOfficer(post(url + "/dispose").content(disposal(TODAY.minusDays(6)))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.ended-before-assigned"));

		// Nothing came of any of it: the asset is where it was, with whom it was.
		asOfficer(get(url)).andExpect(jsonPath("$.status").value("IN_USE"))
			.andExpect(jsonPath("$.disposal").doesNotExist())
			.andExpect(jsonPath("$.assignment.holder.name").value("Sunil Fernando"));
		asOfficer(get(url + "/history")).andExpect(jsonPath("$.content[*].type", contains("REGISTERED", "ASSIGNED")));

		// Every way of leaving is accepted, with or without a reference.
		asOfficer(post(url + "/dispose")
			.content("{\"disposedOn\": \"%s\", \"method\": \"LOST\", \"reason\": \"Stolen from the vehicle\"}"
				.formatted(TODAY)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.disposal.method").value("LOST"))
			.andExpect(jsonPath("$.disposal.reference").doesNotExist());
		asOfficer(get(url + "/history"))
			.andExpect(jsonPath("$.content[2].note").value("Lost or stolen on " + TODAY + ". Stolen from the vehicle"));
	}

	@Test
	void withdrawingAnEntryEndsWhoeverWasSaidToHoldIt() throws Exception {
		String url = registered("Entered twice");
		assign(url, toMember(this.sunil, null, TODAY.minusDays(2))).andExpect(status().isOk());

		asOfficer(post(url + "/withdraw").content("{\"reason\": \"Entered twice\"}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("WITHDRAWN"))
			.andExpect(jsonPath("$.assignment").doesNotExist());

		asOfficer(get(url + "/assignments")).andExpect(jsonPath("$[0].endedOn").value(TODAY.toString()));
		as(this.sunil.session(), get(assets(this.a) + "/mine")).andExpect(jsonPath("$", hasSize(0)));
		assign(url, toMember(this.sunil, null, null)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.withdrawn"));
		asOfficer(put(url + "/location").content("{\"locationId\": \"%s\"}".formatted(this.polonnaruwa)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.withdrawn"));
	}

	// --- finding assets by who holds them ----------------------------------------------------

	@Test
	void theRegisterCanBeNarrowedByWhoHoldsWhat() throws Exception {
		String laptop = registered("Laptop");
		String gateSwitch = registered("Switch");
		registered("Spare monitor");
		assign(laptop, toMember(this.sunil, this.finance, null)).andExpect(status().isOk());
		assign(gateSwitch, "{\"holderName\": \"K. Perera (gate house)\"}").andExpect(status().isOk());

		asOfficer(get(assets(this.a)).param("holderMembershipId", this.sunil.membershipId().toString()))
			.andExpect(jsonPath("$.content[*].description", contains("Laptop")));
		asOfficer(get(assets(this.a)).param("departmentId", this.finance))
			.andExpect(jsonPath("$.content[*].description", contains("Laptop")));
		asOfficer(get(assets(this.a)).param("departmentId", this.administration))
			.andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(assets(this.a)).param("holderMembershipId", this.sunil.membershipId().toString())
			.param("departmentId", this.administration)).andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(assets(this.a)).param("assigned", "true").param("sort", "assetNumber"))
			.andExpect(jsonPath("$.content[*].description", contains("Laptop", "Switch")))
			.andExpect(jsonPath("$.page.totalElements").value(2));
		asOfficer(get(assets(this.a)).param("assigned", "false"))
			.andExpect(jsonPath("$.content[*].description", contains("Spare monitor")))
			.andExpect(jsonPath("$.content[0].assignment").doesNotExist());
		// A holder who has no account is found by name, with the signs that mean "anything" taken literally.
		asOfficer(get(assets(this.a)).param("q", "PERERA"))
			.andExpect(jsonPath("$.content[*].description", contains("Switch")));
		asOfficer(get(assets(this.a)).param("q", "k%perera")).andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(assets(this.a)).param("holderMembershipId", "not-an-id")).andExpect(status().isBadRequest());

		// Only who holds it now counts, not who once did.
		unassign(gateSwitch, "{}").andExpect(status().isOk());
		asOfficer(get(assets(this.a)).param("q", "perera")).andExpect(jsonPath("$.content", hasSize(0)));
		assign(laptop, toDepartment(this.administration, null)).andExpect(status().isOk());
		asOfficer(get(assets(this.a)).param("holderMembershipId", this.sunil.membershipId().toString()))
			.andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(assets(this.a)).param("departmentId", this.administration))
			.andExpect(jsonPath("$.content[*].description", contains("Laptop")));
	}

	// --- the equipment one holds -------------------------------------------------------------

	@Test
	void everyMemberSeesTheEquipmentTheyHoldAndNoMoreOfTheRegister() throws Exception {
		JoinedMember nimal = join(this.a, "Nimal Silva", this.finance, "STAFF");
		String laptop = registered("Dell Latitude 5420", "\"serialNumber\": \"5CG1234XYZ\", \"purchaseCost\": 325000,"
				+ " \"supplier\": \"Metropolitan Computers (Pvt) Ltd\", \"notes\": \"Bought from the 2026 vote\"");
		String monitor = registered("Dell 24 inch monitor");
		String printer = registered("Division printer");
		String other = registered("Nimal's laptop");
		assign(monitor, toMember(this.sunil, this.finance, TODAY.minusDays(1))).andExpect(status().isOk());
		assign(laptop, toMember(this.sunil, null, TODAY.minusDays(7))).andExpect(status().isOk());
		assign(printer, toDepartment(this.finance, null)).andExpect(status().isOk());
		assign(other, toMember(nimal, this.finance, null)).andExpect(status().isOk());
		String mine = assets(this.a) + "/mine";

		as(this.sunil.session(), get(mine)).andExpect(status().isOk())
			// By asset number; neither the division's printer nor a colleague's laptop.
			.andExpect(jsonPath("$[*].description", contains("Dell Latitude 5420", "Dell 24 inch monitor")))
			.andExpect(jsonPath("$[0].id").isNotEmpty())
			.andExpect(jsonPath("$[0].assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$[0].status").value("IN_USE"))
			.andExpect(jsonPath("$[0].category").value("OTHER"))
			.andExpect(jsonPath("$[0].serialNumber").value("5CG1234XYZ"))
			.andExpect(jsonPath("$[0].condition").value("GOOD"))
			.andExpect(jsonPath("$[0].location.code").value("HO"))
			.andExpect(jsonPath("$[0].holder.membershipId").value(this.sunil.membershipId().toString()))
			.andExpect(jsonPath("$[0].holder.name").value("Sunil Fernando"))
			.andExpect(jsonPath("$[0].department").doesNotExist())
			.andExpect(jsonPath("$[0].assignedOn").value(TODAY.minusDays(7).toString()))
			.andExpect(jsonPath("$[1].department.code").value("FIN"))
			// What it cost and where it was bought is the register's business.
			.andExpect(jsonPath("$[0].purchaseCost").doesNotExist())
			.andExpect(jsonPath("$[0].supplier").doesNotExist())
			.andExpect(jsonPath("$[0].notes").doesNotExist())
			.andExpect(jsonPath("$[0].registeredBy").doesNotExist());
		as(nimal.session(), get(mine)).andExpect(jsonPath("$[*].description", contains("Nimal's laptop")));
		// Those who keep the register have the same view of what is on their own desk.
		asOfficer(get(mine)).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
		this.mockMvc.perform(get(mine)).andExpect(status().isUnauthorized());

		// Seeing one's own equipment opens nothing else of the register.
		MockHttpSession staff = this.sunil.session();
		as(staff, get(assets(this.a))).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.forbidden"));
		as(staff, get(laptop)).andExpect(status().isForbidden());
		as(staff, get(laptop + "/assignments")).andExpect(status().isForbidden());
		as(staff, get(laptop + "/history")).andExpect(status().isForbidden());
		as(staff, get(assets(this.a) + "/department")).andExpect(status().isForbidden());
		as(staff, put(other + "/assignment").content(toMember(this.sunil, null, null))).andExpect(status().isForbidden());
		as(staff, post(laptop + "/unassign").content("{}")).andExpect(status().isForbidden());
		as(staff, put(laptop + "/location").content("{\"locationId\": \"%s\"}".formatted(this.polonnaruwa)))
			.andExpect(status().isForbidden());
		as(staff, put(laptop + "/status").content("{\"status\": \"UNDER_REPAIR\"}")).andExpect(status().isForbidden());
		as(staff, put(laptop + "/condition").content("{\"condition\": \"POOR\"}")).andExpect(status().isForbidden());
		as(staff, post(laptop + "/dispose").content(disposal(TODAY))).andExpect(status().isForbidden());
		asOfficer(get(laptop)).andExpect(jsonPath("$.status").value("IN_USE"))
			.andExpect(jsonPath("$.assignment.holder.name").value("Sunil Fernando"));

		// What is taken back, passed on or gone is no longer theirs.
		unassign(laptop, "{}").andExpect(status().isOk());
		assign(monitor, toMember(nimal, this.finance, null)).andExpect(status().isOk());
		as(this.sunil.session(), get(mine)).andExpect(jsonPath("$", hasSize(0)));
		as(nimal.session(), get(mine))
			.andExpect(jsonPath("$[*].description", contains("Dell 24 inch monitor", "Nimal's laptop")));
		asOfficer(post(other + "/dispose").content(disposal(TODAY))).andExpect(status().isOk());
		as(nimal.session(), get(mine)).andExpect(jsonPath("$[*].description", contains("Dell 24 inch monitor")));
	}

	@Test
	void everyRoleMaySeeItsOwnEquipmentAndOnlyDepartmentManagersTheirDepartments() throws Exception {
		for (String role : new String[] { "INSTITUTION_ADMIN", "IT_OFFICER", "ASSET_MANAGER", "DEPARTMENT_MANAGER",
				"STAFF" }) {
			MockHttpSession session = TestInstitutions.join(this.mockMvc, this.a, role).session();
			this.mockMvc.perform(get(base(this.a) + "/membership").session(session))
				.andExpect(jsonPath("$.permissions", hasItems("institution.asset.view-own")));
			as(session, get(assets(this.a) + "/mine")).andExpect(status().isOk());
			as(session, get(assets(this.a) + "/department"))
				.andExpect("DEPARTMENT_MANAGER".equals(role) ? status().isOk() : status().isForbidden());
		}
	}

	@Test
	void aDepartmentManagerSeesWhatTheirDepartmentHas() throws Exception {
		JoinedMember manager = join(this.a, "Head of Finance", this.finance, "DEPARTMENT_MANAGER");
		JoinedMember unplaced = join(this.a, "Manager Without Division", null, "DEPARTMENT_MANAGER");
		String laptop = registered("Sunil's laptop", "\"purchaseCost\": 325000");
		String printer = registered("Division printer");
		String elsewhere = registered("Administration's scanner");
		String personal = registered("A laptop given to Sunil alone");
		assign(laptop, toMember(this.sunil, this.finance, TODAY.minusDays(4))).andExpect(status().isOk());
		assign(printer, toDepartment(this.finance, TODAY.minusDays(1))).andExpect(status().isOk());
		assign(elsewhere, toDepartment(this.administration, null)).andExpect(status().isOk());
		assign(personal, toMember(this.sunil, null, null)).andExpect(status().isOk());
		String department = assets(this.a) + "/department";

		as(manager.session(), get(department)).andExpect(status().isOk())
			// Most recently given out first; only what was given out naming the division.
			.andExpect(jsonPath("$.content[*].description", contains("Division printer", "Sunil's laptop")))
			.andExpect(jsonPath("$.page.totalElements").value(2))
			.andExpect(jsonPath("$.content[0].holder").doesNotExist())
			.andExpect(jsonPath("$.content[0].department.code").value("FIN"))
			.andExpect(jsonPath("$.content[0].assignedOn").value(TODAY.minusDays(1).toString()))
			.andExpect(jsonPath("$.content[1].holder.name").value("Sunil Fernando"))
			.andExpect(jsonPath("$.content[1].assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.content[1].location.code").value("HO"))
			.andExpect(jsonPath("$.content[1].purchaseCost").doesNotExist());
		as(manager.session(), get(department).param("size", "1").param("page", "1"))
			.andExpect(jsonPath("$.content[*].description", contains("Sunil's laptop")));
		// The manager's own desk is another question, and the register stays closed to them.
		as(manager.session(), get(assets(this.a) + "/mine")).andExpect(jsonPath("$", hasSize(0)));
		as(manager.session(), get(assets(this.a))).andExpect(status().isForbidden());
		as(manager.session(), get(assets(this.a)).param("departmentId", this.administration))
			.andExpect(status().isForbidden());
		as(manager.session(), get(laptop)).andExpect(status().isForbidden());
		as(manager.session(), put(printer + "/assignment").content(toDepartment(this.administration, null)))
			.andExpect(status().isForbidden());
		// A manager placed in no department is shown nothing rather than everything.
		as(unplaced.session(), get(department)).andExpect(status().isOk())
			.andExpect(jsonPath("$.content", hasSize(0)))
			.andExpect(jsonPath("$.page.totalElements").value(0));

		// What moves to another division leaves the list.
		assign(printer, toDepartment(this.administration, null)).andExpect(status().isOk());
		as(manager.session(), get(department))
			.andExpect(jsonPath("$.content[*].description", contains("Sunil's laptop")));
	}

	// --- keeping institutions apart ----------------------------------------------------------

	@Test
	void anotherInstitutionsPeoplePlacesAndAssetsAreOutOfReach() throws Exception {
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		JoinedMember staffOfB = join(this.b, "Someone From B", null, "STAFF");
		String departmentOfB = department(this.b, "FIN", "B's finance");
		String officeOfB = location(this.b, "HO", "B's office");
		String url = registered("A's laptop");
		String id = url.substring(url.lastIndexOf('/') + 1);
		assign(url, toMember(this.sunil, this.finance, null)).andExpect(status().isOk());

		// B's people and departments cannot hold A's equipment.
		assign(url, toMember(staffOfB, null, null)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("membership.not-found"));
		assign(url, toDepartment(departmentOfB, null)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("department.not-found"));

		// B's officer has no way to A's asset: not through A's address, and not through their own.
		String[][] requests = { { "GET", "/assignments", null }, { "PUT", "/assignment", toMember(staffOfB, null, null) },
				{ "POST", "/unassign", "{}" }, { "PUT", "/location", "{\"locationId\": \"%s\"}".formatted(officeOfB) },
				{ "PUT", "/status", "{\"status\": \"UNDER_REPAIR\"}" }, { "PUT", "/condition", "{\"condition\": \"POOR\"}" },
				{ "POST", "/dispose", disposal(TODAY) } };
		for (String[] request : requests) {
			for (Institution through : new Institution[] { this.a, this.b }) {
				String address = assets(through) + "/" + id + request[1];
				MockHttpServletRequestBuilder builder = switch (request[0]) {
					case "GET" -> get(address);
					case "PUT" -> put(address).content(request[2]);
					default -> post(address).content(request[2]);
				};
				as(officerOfB.session(), builder).andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value((through == this.a) ? "institution.not-found" : "asset.not-found"));
			}
		}
		as(officerOfB.session(), get(assets(this.a) + "/mine")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(officerOfB.session(), get(assets(this.a) + "/department")).andExpect(status().isNotFound());
		as(this.sunil.session(), get(assets(this.b) + "/mine")).andExpect(status().isNotFound());
		// Neither does asking B's register for what A's people or divisions hold.
		as(officerOfB.session(), get(assets(this.b)).param("holderMembershipId", this.sunil.membershipId().toString()))
			.andExpect(jsonPath("$.content", hasSize(0)));
		as(officerOfB.session(), get(assets(this.b)).param("departmentId", this.finance))
			.andExpect(jsonPath("$.content", hasSize(0)));
		as(officerOfB.session(), get(assets(this.b)).param("assigned", "true"))
			.andExpect(jsonPath("$.content", hasSize(0)));
		as(officerOfB.session(), get(assets(this.b)).param("q", "laptop")).andExpect(jsonPath("$.content", hasSize(0)));

		asOfficer(get(url)).andExpect(jsonPath("$.status").value("IN_USE"))
			.andExpect(jsonPath("$.condition").value("GOOD"))
			.andExpect(jsonPath("$.location.code").value("HO"))
			.andExpect(jsonPath("$.assignment.holder.name").value("Sunil Fernando"));
		asOfficer(get(url + "/history")).andExpect(jsonPath("$.content", hasSize(2)));
	}

	/** The database itself keeps the record of who holds what apart. */
	@Test
	void theDatabaseKeepsWhoHoldsWhatApartForPlainSql() throws Exception {
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		String officeOfB = location(this.b, "HO", "B's office");
		String departmentOfB = department(this.b, "FIN", "B's finance");
		UUID assetOfB = UUID.fromString(id(as(officerOfB.session(), post(assets(this.b)).content(
				"{\"category\": \"OTHER\", \"description\": \"B's printer\", \"locationId\": \"%s\"}".formatted(officeOfB)))));
		String url = registered("A's laptop");
		UUID assetOfA = UUID.fromString(url.substring(url.lastIndexOf('/') + 1));
		assign(url, toMember(this.sunil, this.finance, null)).andExpect(status().isOk());
		UUID admin = TestData.adminId(this.jdbcTemplate);

		Long seenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM asset_assignment", Long.class));
		Integer endedByB = TestData.inInstitution(this.transactionTemplate, this.b.id(), () -> this.jdbcTemplate
			.update("UPDATE asset_assignment SET ended_on = current_date, ended_by = ?", officerOfB.membershipId()));
		Long seenByNobody = this.transactionTemplate
			.execute((status) -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM asset_assignment", Long.class));

		assertThat(seenByB).isZero();
		assertThat(endedByB).isZero();
		assertThat(seenByNobody).isZero();
		asOfficer(get(url)).andExpect(jsonPath("$.assignment.holder.name").value("Sunil Fernando"));

		// Nothing of A's can be written into B's record, even with plain SQL.
		String insert = """
				INSERT INTO asset_assignment (institution_id, asset_id, holder_membership_id, department_id, assigned_on,
				                              assigned_by, created_by, updated_by)
				VALUES (?, ?, ?, ?, current_date, ?, ?, ?)
				""";
		refusedIn(this.b, insert, "fk_asset_assignment_asset", this.b.id(), assetOfA, officerOfB.membershipId(), null,
				officerOfB.membershipId(), admin, admin);
		refusedIn(this.b, insert, "fk_asset_assignment_holder", this.b.id(), assetOfB, this.sunil.membershipId(), null,
				officerOfB.membershipId(), admin, admin);
		refusedIn(this.b, insert, "fk_asset_assignment_department", this.b.id(), assetOfB, null,
				UUID.fromString(this.finance), officerOfB.membershipId(), admin, admin);
		refusedIn(this.b, insert, "fk_asset_assignment_assigned_by", this.b.id(), assetOfB, null,
				UUID.fromString(departmentOfB), this.officer.membershipId(), admin, admin);
		// And B cannot write a row that says it belongs to A.
		refusedIn(this.b, insert, "row-level security", this.a.id(), assetOfA, this.sunil.membershipId(), null,
				this.officer.membershipId(), admin, admin);
	}

	/** The rules of holding and disposal hold even for SQL that skips the application. */
	@Test
	void theDatabaseHoldsTheRulesOfHoldingAndDisposalItself() throws Exception {
		String url = registered("Dell OptiPlex 3080", "\"purchasedOn\": \"2021-03-15\"");
		UUID asset = UUID.fromString(url.substring(url.lastIndexOf('/') + 1));
		assign(url, toMember(this.sunil, null, TODAY.minusDays(3))).andExpect(status().isOk());
		UUID admin = TestData.adminId(this.jdbcTemplate);
		UUID recorder = this.officer.membershipId();
		String insert = """
				INSERT INTO asset_assignment (institution_id, asset_id, holder_membership_id, holder_name, department_id,
				                              assigned_on, assigned_by, ended_on, ended_by, created_by, updated_by)
				VALUES (?, ?, ?, ?, ?, current_date - 20, ?, ?::date, ?, ?, ?)
				""";
		String ended = TODAY.minusDays(10).toString();

		// One holder at a time.
		refusedIn(this.a, insert, "uq_asset_assignment_current", this.a.id(), asset, null, "Someone else", null, recorder,
				null, null, admin, admin);
		// Somebody, named one way, and not by an empty name.
		refusedIn(this.a, insert, "ck_asset_assignment_holder", this.a.id(), asset, null, null, null, recorder, ended,
				recorder, admin, admin);
		refusedIn(this.a, insert, "ck_asset_assignment_holder", this.a.id(), asset, this.sunil.membershipId(),
				"Sunil Fernando", null, recorder, ended, recorder, admin, admin);
		refusedIn(this.a, insert, "ck_asset_assignment_holder", this.a.id(), asset, null, "  ", null, recorder, ended,
				recorder, admin, admin);
		// A period ends on a day and by someone, or not at all, and not before it began.
		refusedIn(this.a, insert, "ck_asset_assignment_end", this.a.id(), asset, null, "K. Perera", null, recorder, ended,
				null, admin, admin);
		refusedIn(this.a, insert, "ck_asset_assignment_end", this.a.id(), asset, null, "K. Perera", null, recorder,
				TODAY.minusDays(25).toString(), recorder, admin, admin);
		refusedIn(this.a, "UPDATE asset_assignment SET ended_on = assigned_on - 1, ended_by = ? WHERE asset_id = ?",
				"ck_asset_assignment_end", recorder, asset);
		refusedIn(this.a, "UPDATE asset_assignment SET note = '  ' WHERE asset_id = ?", "ck_asset_assignment_note",
				asset);
		// A period that is over, said properly, is accepted: the rules are not simply refusing everything.
		assertThat(TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> this.jdbcTemplate.update(insert,
				this.a.id(), asset, null, "K. Perera", null, recorder, ended, recorder, admin, admin)))
			.isEqualTo(1);
		asOfficer(get(url + "/assignments")).andExpect(jsonPath("$[*].holder.name", contains("Sunil Fernando", "K. Perera")));

		// Exactly the assets that have left say when, how and why.
		refusedIn(this.a, "UPDATE asset SET status = 'DISPOSED' WHERE id = ?", "ck_asset_disposal", asset);
		refusedIn(this.a, "UPDATE asset SET disposed_on = current_date, disposal_method = 'SOLD',"
				+ " disposal_reason = 'Auctioned' WHERE id = ?", "ck_asset_disposal", asset);
		refusedIn(this.a, "UPDATE asset SET status = 'DISPOSED', disposed_on = current_date, disposal_method = 'SOLD'"
				+ " WHERE id = ?", "ck_asset_disposal", asset);
		refusedIn(this.a, "UPDATE asset SET status = 'DISPOSED', disposed_on = current_date,"
				+ " disposal_reason = 'Auctioned' WHERE id = ?", "ck_asset_disposal", asset);
		refusedIn(this.a, "UPDATE asset SET status = 'DISPOSED', disposed_on = current_date, disposal_method = 'SOLD',"
				+ " disposal_reason = '  ' WHERE id = ?", "ck_asset_disposal", asset);
		refusedIn(this.a, "UPDATE asset SET disposal_reference = 'BOS/2026/14' WHERE id = ?", "ck_asset_disposal",
				asset);
		refusedIn(this.a, "UPDATE asset SET status = 'DISPOSED', disposed_on = current_date, disposal_method = 'BURNT',"
				+ " disposal_reason = 'Fire' WHERE id = ?", "ck_asset_disposal_method", asset);
		refusedIn(this.a, "UPDATE asset SET status = 'DISPOSED', disposed_on = '2021-03-14', disposal_method = 'SOLD',"
				+ " disposal_reason = 'Auctioned' WHERE id = ?", "ck_asset_disposed_after_purchase", asset);
		// Who held what can be added to and ended, never erased.
		refusedIn(this.a, "DELETE FROM asset_assignment WHERE asset_id = ?", "permission denied", asset);

		asOfficer(get(url)).andExpect(jsonPath("$.status").value("IN_USE"))
			.andExpect(jsonPath("$.disposal").doesNotExist())
			.andExpect(jsonPath("$.assignment.holder.name").value("Sunil Fernando"));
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
