package com.civicdesk.asset;

import java.math.BigDecimal;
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
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Maintenance records and the service history of an asset, end to end: the application and
 * its real database. Covers what is written down and what is refused, that a record is
 * withdrawn and never edited, what the service history gathers from the other records that
 * name the asset, who may read and write, and that none of it reaches across institutions.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class AssetMaintenanceIT {

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Colombo"));

	private static final String SHOP = "ABC Computers, Colombo 03";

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

	@BeforeEach
	void twoInstitutionsAndAnItOfficer() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		this.headOffice = location(this.a, "HO", "Head Office");
	}

	private static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	private String assets() {
		return base(this.a) + "/assets";
	}

	private String cases() {
		return base(this.a) + "/cases";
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

	private String department(Institution institution, String code, String name) throws Exception {
		return id(asAdminOf(institution, post(base(institution) + "/departments")
			.content("{\"code\": \"%s\", \"name\": \"%s\"}".formatted(code, name))));
	}

	/** Someone who joins the institution under their own name, placed in a department if one is given. */
	private JoinedMember join(Institution institution, String name, String departmentId, String role) throws Exception {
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

	/** Enters an asset at Head Office and returns its URL. */
	private String asset(String description, String extra) throws Exception {
		return assets() + "/"
				+ id(asOfficer(post(assets()).content("{\"category\": \"DESKTOP\", \"description\": \"%s\","
					.formatted(description)
						+ " \"locationId\": \"%s\"%s}".formatted(this.headOffice, (extra != null) ? ", " + extra : ""))));
	}

	/** A desktop bought four hundred days ago. */
	private String desktop() throws Exception {
		return asset("Dell OptiPlex 3080", "\"purchasedOn\": \"%s\"".formatted(TODAY.minusDays(400)));
	}

	private static String assetId(String url) {
		return url.substring(url.lastIndexOf('/') + 1);
	}

	private static String work(String kind, LocalDate on, String by, String extra) {
		return "{\"performedOn\": \"%s\", \"kind\": \"%s\", \"description\": \"Replaced the power supply.\","
			.formatted(on, kind) + " \"performedBy\": \"%s\"%s}".formatted(by, (extra != null) ? ", " + extra : "");
	}

	private static String repairCase(String title, String extra) {
		return "{\"type\": \"EQUIPMENT_REPAIR\", \"category\": \"COMPUTER\", \"title\": \"%s\","
			.formatted(title) + " \"description\": \"It does not start.\"%s}".formatted((extra != null) ? ", " + extra : "");
	}

	// --- writing work down -------------------------------------------------------------------

	@Test
	void workDoneOnAnAssetIsWrittenDownAndListedTheLatestFirst() throws Exception {
		String url = desktop();
		ResultActions reported = asOfficer(post(cases()).content(repairCase("Will not start", null)));
		String caseId = id(reported);
		String caseNumber = read(reported, "$.caseNumber");

		asOfficer(post(url + "/maintenance").content(work("SERVICE", TODAY.minusDays(10), "IT Unit", null)))
			.andExpect(status().isCreated());
		String repair = id(asOfficer(post(url + "/maintenance").content("""
				{"performedOn": "%s", "kind": "REPAIR", "description": "  Replaced the power supply.  ",
				 "performedBy": " ABC Computers ", "cost": 12500, "caseId": "%s"}
				""".formatted(TODAY, caseId)))
			.andExpect(jsonPath("$.performedOn").value(TODAY.toString()))
			.andExpect(jsonPath("$.kind").value("REPAIR"))
			.andExpect(jsonPath("$.description").value("Replaced the power supply."))
			.andExpect(jsonPath("$.performedBy").value("ABC Computers"))
			.andExpect(jsonPath("$.cost").value(12500.0))
			.andExpect(jsonPath("$.linkedCase.id").value(caseId))
			.andExpect(jsonPath("$.linkedCase.caseNumber").value(caseNumber))
			.andExpect(jsonPath("$.linkedCase.title").value("Will not start"))
			.andExpect(jsonPath("$.recordedBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.withdrawn").value(false))
			.andExpect(jsonPath("$.withdrawnReason").doesNotExist())
			.andExpect(jsonPath("$.withdrawnBy").doesNotExist())
			.andExpect(jsonPath("$.recordedAt").exists()));
		asOfficer(post(url + "/maintenance").content(work("INSPECTION", TODAY.minusDays(200), "Internal Audit", null)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.cost").doesNotExist())
			.andExpect(jsonPath("$.linkedCase").doesNotExist());

		// The latest work first, whatever order it was written down in.
		asOfficer(get(url + "/maintenance")).andExpect(status().isOk())
			.andExpect(jsonPath("$.page.totalElements").value(3))
			.andExpect(jsonPath("$.content[*].kind", contains("REPAIR", "SERVICE", "INSPECTION")))
			.andExpect(jsonPath("$.content[0].id").value(repair))
			.andExpect(jsonPath("$.content[0].linkedCase.caseNumber").value(caseNumber));
		asOfficer(get(url + "/maintenance").param("size", "1").param("page", "2"))
			.andExpect(jsonPath("$.content[*].kind", contains("INSPECTION")));

		// The asset's own history says that work was written down, by whom, and under which case.
		asOfficer(get(url + "/history"))
			.andExpect(jsonPath("$.content[*].type",
					contains("REGISTERED", "MAINTENANCE_RECORDED", "MAINTENANCE_RECORDED", "MAINTENANCE_RECORDED")))
			.andExpect(jsonPath("$.content[1].note").value("Service on " + TODAY.minusDays(10) + " by IT Unit"))
			.andExpect(jsonPath("$.content[2].note")
				.value("Repair on " + TODAY + " by ABC Computers, under " + caseNumber))
			.andExpect(jsonPath("$.content[2].actor.membershipId").value(this.officer.membershipId().toString()));
		// Writing work down says nothing about the state the asset is in: that stays a decision.
		asOfficer(get(url)).andExpect(jsonPath("$.status").value("IN_STORE"))
			.andExpect(jsonPath("$.condition").value("GOOD"));
	}

	@Test
	void aRecordEnteredByMistakeIsWithdrawnAndStaysOnRecord() throws Exception {
		String url = desktop();
		String other = asset("Another computer", null);
		String record = id(asOfficer(post(url + "/maintenance").content(work("REPAIR", TODAY, "ABC Computers", null))));
		String kept = id(asOfficer(post(url + "/maintenance").content(work("SERVICE", TODAY.minusDays(1), "IT Unit", null))));
		String withdraw = url + "/maintenance/" + record + "/withdraw";

		asOfficer(post(withdraw).content("{\"reason\": \"  \"}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		// A record is withdrawn where it was written: under its own asset.
		asOfficer(post(other + "/maintenance/" + record + "/withdraw").content("{\"reason\": \"Entered twice\"}"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.maintenance-not-found"));
		asOfficer(post(url + "/maintenance/" + UUID.randomUUID() + "/withdraw").content("{\"reason\": \"Entered twice\"}"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.maintenance-not-found"));

		asOfficer(post(withdraw).content("{\"reason\": \" It was the other computer \"}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(record))
			.andExpect(jsonPath("$.withdrawn").value(true))
			.andExpect(jsonPath("$.withdrawnReason").value("It was the other computer"))
			.andExpect(jsonPath("$.withdrawnBy.membershipId").value(this.officer.membershipId().toString()))
			// What it said stays as it was written.
			.andExpect(jsonPath("$.kind").value("REPAIR"))
			.andExpect(jsonPath("$.performedBy").value("ABC Computers"));
		asOfficer(post(withdraw).content("{\"reason\": \"Again\"}")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.maintenance-withdrawn"));

		// It is still listed, marked; the service history leaves it out.
		asOfficer(get(url + "/maintenance")).andExpect(jsonPath("$.content[*].id", contains(record, kept)))
			.andExpect(jsonPath("$.content[*].withdrawn", contains(true, false)));
		asOfficer(get(url + "/service-history")).andExpect(jsonPath("$[*].id", contains(kept)));
		asOfficer(get(url + "/history"))
			.andExpect(jsonPath("$.content[*].type",
					contains("REGISTERED", "MAINTENANCE_RECORDED", "MAINTENANCE_RECORDED", "MAINTENANCE_WITHDRAWN")))
			.andExpect(jsonPath("$.content[3].note")
				.value("Repair on " + TODAY + " by ABC Computers. It was the other computer"));
	}

	@Test
	void whatIsWrittenDownMustMakeSense() throws Exception {
		String url = desktop();
		String maintenance = url + "/maintenance";

		for (String incomplete : new String[] {
				"{\"kind\": \"REPAIR\", \"description\": \"Fixed\", \"performedBy\": \"IT Unit\"}",
				"{\"performedOn\": \"%s\", \"description\": \"Fixed\", \"performedBy\": \"IT Unit\"}".formatted(TODAY),
				"{\"performedOn\": \"%s\", \"kind\": \"REPAIR\", \"description\": \" \", \"performedBy\": \"IT Unit\"}"
					.formatted(TODAY),
				"{\"performedOn\": \"%s\", \"kind\": \"REPAIR\", \"description\": \"Fixed\"}".formatted(TODAY),
				work("REPAIR", TODAY, "IT Unit", "\"cost\": -1"), work("REPAIR", TODAY, "IT Unit", "\"cost\": 10.005"),
				work("REPAIR", TODAY, "x".repeat(201), null) }) {
			asOfficer(post(maintenance).content(incomplete)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("validation.failed"));
		}
		for (String unreadable : new String[] { work("PAINTING", TODAY, "IT Unit", null),
				work("REPAIR", TODAY, "IT Unit", "\"caseId\": \"CASE-0001\""),
				"{\"performedOn\": \"yesterday\", \"kind\": \"REPAIR\", \"description\": \"Fixed\", \"performedBy\": \"Me\"}" }) {
			asOfficer(post(maintenance).content(unreadable)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("request.invalid"));
		}
		asOfficer(post(maintenance).content(work("REPAIR", TODAY.plusDays(2), "IT Unit", null)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("asset.date-in-future"));
		asOfficer(post(maintenance).content(work("REPAIR", TODAY.minusDays(401), "IT Unit", null)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.maintained-before-purchase"));
		asOfficer(post(maintenance).content(work("REPAIR", TODAY, "IT Unit", "\"caseId\": \"" + UUID.randomUUID() + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		String noSuchAsset = assets() + "/" + UUID.randomUUID();
		asOfficer(post(noSuchAsset + "/maintenance").content(work("REPAIR", TODAY, "IT Unit", null)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		asOfficer(get(noSuchAsset + "/maintenance")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		asOfficer(get(noSuchAsset + "/service-history")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));

		// The day it was bought and today are both in time.
		asOfficer(post(maintenance).content(work("INSPECTION", TODAY.minusDays(400), "Stores", null)))
			.andExpect(status().isCreated());
		asOfficer(post(maintenance).content(work("REPAIR", TODAY, "IT Unit", "\"cost\": 0")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.cost").value(0.0));
		// Nothing that was refused was written down, on the asset or in its history.
		asOfficer(get(maintenance)).andExpect(jsonPath("$.page.totalElements").value(2));
		asOfficer(get(url + "/history")).andExpect(jsonPath("$.content", hasSize(3)));
	}

	@Test
	void theEntryOfAnAssetThatHasLeftTheRegisterIsClosedToNewWork() throws Exception {
		String url = desktop();
		String record = id(asOfficer(post(url + "/maintenance").content(work("REPAIR", TODAY, "ABC Computers", null))));
		asOfficer(post(url + "/dispose").content("""
				{"disposedOn": "%s", "method": "CONDEMNED", "reason": "Beyond economical repair."}
				""".formatted(TODAY))).andExpect(status().isOk());
		String mistake = asset("Entered twice", null);
		asOfficer(post(mistake + "/withdraw").content("{\"reason\": \"Entered twice\"}")).andExpect(status().isOk());

		asOfficer(post(url + "/maintenance").content(work("INSPECTION", TODAY, "Board of survey", null)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.disposed"));
		asOfficer(post(url + "/maintenance/" + record + "/withdraw").content("{\"reason\": \"Too late\"}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.disposed"));
		asOfficer(post(mistake + "/maintenance").content(work("REPAIR", TODAY, "IT Unit", null)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.withdrawn"));

		// What was done to it while it was here can still be read.
		asOfficer(get(url + "/maintenance")).andExpect(jsonPath("$.content[*].id", contains(record)))
			.andExpect(jsonPath("$.content[0].withdrawn").value(false));
		asOfficer(get(url + "/service-history")).andExpect(jsonPath("$[*].kind", contains("MAINTENANCE")));
	}

	@Test
	void theCaseWorkWasDoneUnderMustBeOneTheWriterMaySee() throws Exception {
		JoinedMember storeKeeper = TestInstitutions.join(this.mockMvc, this.a, "ASSET_MANAGER");
		String url = desktop();
		ResultActions reported = asOfficer(post(cases()).content(repairCase("Reported by the IT officer", null)));
		String caseOfOfficer = id(reported);
		String number = read(reported, "$.caseNumber");
		String own = id(as(storeKeeper.session(), post(cases()).content(repairCase("Reported by the store keeper", null))));

		// The store keeper keeps the register but follows only their own cases: a case they
		// cannot see is, to them, not there.
		as(storeKeeper.session(), post(url + "/maintenance")
			.content(work("REPAIR", TODAY, "ABC Computers", "\"caseId\": \"" + caseOfOfficer + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		as(storeKeeper.session(),
				post(url + "/maintenance").content(work("REPAIR", TODAY, "ABC Computers", "\"caseId\": \"" + own + "\"")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.linkedCase.title").value("Reported by the store keeper"));
		asOfficer(post(url + "/maintenance")
			.content(work("SERVICE", TODAY.minusDays(3), "IT Unit", "\"caseId\": \"" + caseOfOfficer + "\"")))
			.andExpect(status().isCreated());

		// Once it is written down, which case it was done under is part of the asset's story,
		// told to everyone who may see the register: its number and title, and no more.
		as(storeKeeper.session(), get(url + "/maintenance")).andExpect(jsonPath("$.content", hasSize(2)))
			.andExpect(jsonPath("$.content[1].linkedCase.caseNumber").value(number))
			.andExpect(jsonPath("$.content[1].linkedCase.title").value("Reported by the IT officer"))
			.andExpect(jsonPath("$.content[1].linkedCase.description").doesNotExist());
		as(storeKeeper.session(), get(cases() + "/" + caseOfOfficer)).andExpect(status().isNotFound());
	}

	// --- the service history -----------------------------------------------------------------

	@Test
	void theServiceHistoryTellsEverythingDoneWithAnAsset() throws Exception {
		JoinedMember storeKeeper = TestInstitutions.join(this.mockMvc, this.a, "ASSET_MANAGER");
		String finance = department(this.a, "FIN", "Finance Division");
		JoinedMember sunil = join(this.a, "Sunil Fernando", finance, "STAFF");
		String url = desktop();
		String asset = assetId(url);
		String about = "\"assetId\": \"" + asset + "\"";
		// Nothing has been done with it yet.
		asOfficer(get(url + "/service-history")).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));

		asOfficer(put(url + "/assignment").content("""
				{"holderMembershipId": "%s", "departmentId": "%s", "assignedOn": "%s"}
				""".formatted(sunil.membershipId(), finance, TODAY.minusDays(30)))).andExpect(status().isOk());
		String service = id(asOfficer(post(url + "/maintenance").content("""
				{"performedOn": "%s", "kind": "SERVICE", "description": "%s", "performedBy": "IT Unit"}
				""".formatted(TODAY.minusDays(10), "Cleaned. ".repeat(40).strip()))));
		ResultActions reported = as(sunil.session(), post(cases()).content(repairCase("Will not start", about)));
		String caseId = id(reported);
		String caseNumber = read(reported, "$.caseNumber");
		String caseStatus = read(reported, "$.status");
		ResultActions requested = asOfficer(post(base(this.a) + "/transfers").content("""
				{"reason": "For repair.", "from": {"locationId": "%s"}, "to": {"place": "%s"}, "caseId": "%s"}
				""".formatted(this.headOffice, SHOP, caseId)));
		String transferId = id(requested);
		String transferNumber = read(requested, "$.transferNumber");
		String repair = id(asOfficer(post(url + "/maintenance")
			.content(work("REPAIR", TODAY, "ABC Computers", "\"cost\": 12500.50, \"caseId\": \"" + caseId + "\""))));
		String withdrawn = id(asOfficer(post(url + "/maintenance").content(work("UPGRADE", TODAY, "Nobody", null))));
		asOfficer(post(url + "/maintenance/" + withdrawn + "/withdraw").content("{\"reason\": \"Never happened\"}"))
			.andExpect(status().isOk());

		String longAccount = "Cleaned. ".repeat(40).strip();
		asOfficer(get(url + "/service-history")).andExpect(status().isOk())
			// The latest first; within a day, what was written down last: the repair, the transfer, the case.
			.andExpect(jsonPath("$[*].kind", contains("MAINTENANCE", "TRANSFER", "CASE", "MAINTENANCE", "ASSIGNMENT")))
			.andExpect(jsonPath("$[*].date",
					contains(TODAY.toString(), TODAY.toString(), TODAY.toString(), TODAY.minusDays(10).toString(),
							TODAY.minusDays(30).toString())))
			.andExpect(jsonPath("$[0].id").value(repair))
			.andExpect(jsonPath("$[0].reference").value(caseNumber))
			.andExpect(jsonPath("$[0].summary").value("Repair by ABC Computers: Replaced the power supply."))
			.andExpect(jsonPath("$[0].status").doesNotExist())
			.andExpect(jsonPath("$[2].id").value(caseId))
			.andExpect(jsonPath("$[2].reference").value(caseNumber))
			.andExpect(jsonPath("$[2].summary").value("Will not start"))
			.andExpect(jsonPath("$[2].status").value(caseStatus))
			.andExpect(jsonPath("$[1].id").value(transferId))
			.andExpect(jsonPath("$[1].reference").value(transferNumber))
			.andExpect(jsonPath("$[1].summary").value("From Head Office to " + SHOP + ". Has not left."))
			.andExpect(jsonPath("$[1].status").value("REQUESTED"))
			.andExpect(jsonPath("$[3].id").value(service))
			.andExpect(jsonPath("$[3].reference").doesNotExist())
			// A long account of the work is cut short here; the record has all of it.
			.andExpect(jsonPath("$[3].summary").value("Service by IT Unit: " + longAccount.substring(0, 199).strip() + "…"))
			.andExpect(jsonPath("$[4].reference").doesNotExist())
			.andExpect(jsonPath("$[4].summary").value("Held by Sunil Fernando (Finance Division)"))
			.andExpect(jsonPath("$[4].status").value("CURRENT"));

		// It is read from the records themselves, so it says what they say now.
		asOfficer(put(base(this.a) + "/transfers/" + transferId + "/dispatch").content("""
				{"dispatchedOn": "%s", "handedOverBy": "K. Perera"}
				""".formatted(TODAY))).andExpect(status().isOk());
		asOfficer(post(url + "/unassign").content("{\"endedOn\": \"%s\"}".formatted(TODAY))).andExpect(status().isOk());
		String dispatched = read(asOfficer(get(base(this.a) + "/transfers/" + transferId)), "$.status");
		// The store keeper sees the register, and with it the whole story of the asset, though
		// not the case or the transfer themselves.
		as(storeKeeper.session(), get(url + "/service-history"))
			.andExpect(jsonPath("$[1].summary")
				.value("From Head Office to " + SHOP + ". Left on " + TODAY + ", has not arrived."))
			.andExpect(jsonPath("$[1].status").value(dispatched))
			.andExpect(jsonPath("$[4].summary").value("Held by Sunil Fernando (Finance Division) until " + TODAY))
			.andExpect(jsonPath("$[4].status").value("ENDED"));
		as(storeKeeper.session(), get(cases() + "/" + caseId)).andExpect(status().isNotFound());
		as(storeKeeper.session(), get(base(this.a) + "/transfers/" + transferId)).andExpect(status().isForbidden());
		Assertions.assertThat(dispatched).isNotEqualTo("REQUESTED");
	}

	// --- who may read and write ---------------------------------------------------------------

	@Test
	void onlyThoseWhoKeepTheRegisterWriteWorkDownAndOnlyThoseWhoSeeItReadIt() throws Exception {
		String finance = department(this.a, "FIN", "Finance Division");
		JoinedMember holder = join(this.a, "Sunil Fernando", finance, "STAFF");
		JoinedMember manager = join(this.a, "Head of Finance", finance, "DEPARTMENT_MANAGER");
		JoinedMember storeKeeper = TestInstitutions.join(this.mockMvc, this.a, "ASSET_MANAGER");
		String url = desktop();
		asOfficer(put(url + "/assignment").content("""
				{"holderMembershipId": "%s", "departmentId": "%s"}
				""".formatted(holder.membershipId(), finance))).andExpect(status().isOk());
		String record = id(asOfficer(post(url + "/maintenance").content(work("REPAIR", TODAY, "ABC Computers", null))));

		// Holding an asset, or heading the division that has it, does not open its records.
		for (MockHttpSession outsider : new MockHttpSession[] { holder.session(), manager.session() }) {
			as(outsider, get(url + "/maintenance")).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("auth.forbidden"));
			as(outsider, get(url + "/service-history")).andExpect(status().isForbidden());
			as(outsider, post(url + "/maintenance").content(work("REPAIR", TODAY, "Myself", null)))
				.andExpect(status().isForbidden());
			as(outsider, post(url + "/maintenance/" + record + "/withdraw").content("{\"reason\": \"Mine\"}"))
				.andExpect(status().isForbidden());
		}
		this.mockMvc.perform(get(url + "/maintenance")).andExpect(status().isUnauthorized());
		this.mockMvc.perform(get(url + "/service-history")).andExpect(status().isUnauthorized());
		as(TestSessions.signInAsAdmin(this.mockMvc), get(url + "/service-history")).andExpect(status().isForbidden());

		// The store keeper and the institution's administrator keep the register like IT staff.
		as(storeKeeper.session(), post(url + "/maintenance").content(work("SERVICE", TODAY, "Stores", null)))
			.andExpect(status().isCreated());
		as(storeKeeper.session(), post(url + "/maintenance/" + record + "/withdraw").content("{\"reason\": \"Wrong asset\"}"))
			.andExpect(status().isOk());
		asAdminOf(this.a, get(url + "/maintenance")).andExpect(jsonPath("$.page.totalElements").value(2));
		asAdminOf(this.a, get(url + "/service-history")).andExpect(jsonPath("$[*].kind", contains("MAINTENANCE", "ASSIGNMENT")));
	}

	// --- keeping institutions apart ----------------------------------------------------------

	@Test
	void anotherInstitutionSeesAndTouchesNoneOfIt() throws Exception {
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		String officeOfB = location(this.b, "HO", "B's office");
		String url = desktop();
		String caseOfA = id(asOfficer(post(cases()).content(repairCase("A's case", null))));
		String record = id(asOfficer(post(url + "/maintenance").content(work("REPAIR", TODAY, "ABC Computers", null))));
		String inB = base(this.b) + "/assets/";
		String assetOfB = inB + id(as(officerOfB.session(), post(base(this.b) + "/assets").content("""
				{"category": "PRINTER", "description": "B's printer", "locationId": "%s"}
				""".formatted(officeOfB))));

		// A's addresses do not exist for B's officer.
		as(officerOfB.session(), get(url + "/maintenance")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(officerOfB.session(), get(url + "/service-history")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(officerOfB.session(), post(url + "/maintenance").content(work("REPAIR", TODAY, "B", null)))
			.andExpect(status().isNotFound());
		// Under B's own address, A's asset, case and record are not there either.
		String assetOfAInB = inB + assetId(url);
		as(officerOfB.session(), get(assetOfAInB + "/maintenance")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		as(officerOfB.session(), get(assetOfAInB + "/service-history")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		as(officerOfB.session(), post(assetOfAInB + "/maintenance").content(work("REPAIR", TODAY, "B", null)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		as(officerOfB.session(), post(assetOfB + "/maintenance")
			.content(work("REPAIR", TODAY, "B", "\"caseId\": \"" + caseOfA + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		as(officerOfB.session(), post(assetOfB + "/maintenance/" + record + "/withdraw").content("{\"reason\": \"Mine\"}"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.maintenance-not-found"));

		// And the database agrees, whatever the application is asked.
		Long seenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM asset_maintenance", Long.class));
		Integer changedByB = TestData.inInstitution(this.transactionTemplate, this.b.id(), () -> this.jdbcTemplate
			.update("UPDATE asset_maintenance SET withdrawn_reason = 'Erased', withdrawn_by = ?", officerOfB.membershipId()));
		Assertions.assertThat(seenByB).isZero();
		Assertions.assertThat(changedByB).isZero();
		asOfficer(get(url + "/maintenance")).andExpect(jsonPath("$.content[*].id", contains(record)))
			.andExpect(jsonPath("$.content[0].withdrawn").value(false));
		as(officerOfB.session(), get(assetOfB + "/maintenance")).andExpect(jsonPath("$.content", hasSize(0)));
	}

	/** The rules of maintenance records hold even for SQL that skips the application. */
	@Test
	void theDatabaseHoldsTheRulesOfMaintenanceRecordsItself() throws Exception {
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		String officeOfB = location(this.b, "HO", "B's office");
		UUID assetOfA = UUID.fromString(assetId(desktop()));
		UUID assetOfB = UUID.fromString(id(as(officerOfB.session(), post(base(this.b) + "/assets").content("""
				{"category": "PRINTER", "description": "B's printer", "locationId": "%s"}
				""".formatted(officeOfB)))));
		UUID caseOfB = UUID.fromString(
				id(as(officerOfB.session(), post(base(this.b) + "/cases").content(repairCase("B's case", null)))));
		UUID admin = TestData.adminId(this.jdbcTemplate);
		UUID recorder = this.officer.membershipId();
		String insert = """
				INSERT INTO asset_maintenance (institution_id, asset_id, performed_on, kind, description, performed_by,
				                               cost, case_id, recorded_by, created_by, updated_by)
				VALUES (?, ?, current_date, ?, ?, ?, ?, ?, ?, ?, ?)
				""";

		// Said properly, it is accepted: what follows is refused for the reason named.
		Assertions
			.assertThat(TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update(insert, this.a.id(), assetOfA, "REPAIR", "Fixed", "IT Unit",
							new BigDecimal("100.00"), null, recorder, admin, admin)))
			.isEqualTo(1);
		refusedIn(this.a, insert, "ck_asset_maintenance_kind", this.a.id(), assetOfA, "PAINTING", "Fixed", "IT Unit", null,
				null, recorder, admin, admin);
		refusedIn(this.a, insert, "ck_asset_maintenance_description", this.a.id(), assetOfA, "REPAIR", "  ", "IT Unit",
				null, null, recorder, admin, admin);
		refusedIn(this.a, insert, "ck_asset_maintenance_performed_by", this.a.id(), assetOfA, "REPAIR", "Fixed",
				" IT Unit", null, null, recorder, admin, admin);
		refusedIn(this.a, insert, "ck_asset_maintenance_cost", this.a.id(), assetOfA, "REPAIR", "Fixed", "IT Unit",
				new BigDecimal("-0.01"), null, recorder, admin, admin);
		// Work in A cannot be for an asset of B, under a case of B, or written down by a member of B.
		refusedIn(this.a, insert, "fk_asset_maintenance_asset", this.a.id(), assetOfB, "REPAIR", "Fixed", "IT Unit", null,
				null, recorder, admin, admin);
		refusedIn(this.a, insert, "fk_asset_maintenance_case", this.a.id(), assetOfA, "REPAIR", "Fixed", "IT Unit", null,
				caseOfB, recorder, admin, admin);
		refusedIn(this.a, insert, "fk_asset_maintenance_recorded_by", this.a.id(), assetOfA, "REPAIR", "Fixed", "IT Unit",
				null, null, officerOfB.membershipId(), admin, admin);
		// Nor can B write into A.
		refusedIn(this.b, insert, "row-level security", this.a.id(), assetOfA, "REPAIR", "Fixed", "IT Unit", null, null,
				recorder, admin, admin);
		// Exactly the withdrawn records say why and by whom.
		refusedIn(this.a, "UPDATE asset_maintenance SET withdrawn_reason = 'Mistake' WHERE asset_id = ?",
				"ck_asset_maintenance_withdrawn", assetOfA);
		refusedIn(this.a, "UPDATE asset_maintenance SET withdrawn_by = ? WHERE asset_id = ?",
				"ck_asset_maintenance_withdrawn", recorder, assetOfA);
		refusedIn(this.a, "UPDATE asset_maintenance SET withdrawn_reason = '  ', withdrawn_by = ? WHERE asset_id = ?",
				"ck_asset_maintenance_withdrawn", recorder, assetOfA);
		refusedIn(this.a, "UPDATE asset_maintenance SET withdrawn_reason = 'Mistake', withdrawn_by = ? WHERE asset_id = ?",
				"fk_asset_maintenance_withdrawn_by", officerOfB.membershipId(), assetOfA);
		// Records are added and withdrawn, never removed.
		refusedIn(this.a, "DELETE FROM asset_maintenance", "permission denied");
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
