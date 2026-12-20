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
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cases and transfers that name an asset, and the asset following the transfers that carry it,
 * end to end: the application and its real database. Covers what is copied from the register
 * and when, who may name which asset, what an asset is told when it leaves and arrives, and
 * that none of it reaches across institutions.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class AssetLinkIT {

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

	private JoinedMember sunil;

	private String headOffice;

	private String polonnaruwa;

	private String finance;

	@BeforeEach
	void twoInstitutionsAnItOfficerAClerkAndWhereTheyWork() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		this.headOffice = location(this.a, "HO", "Head Office");
		this.polonnaruwa = location(this.a, "POL", "Polonnaruwa Rehabilitation Centre");
		this.finance = department(this.a, "FIN", "Finance Division");
		this.sunil = join(this.a, "Sunil Fernando", this.finance, "STAFF");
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

	private String transfers() {
		return base(this.a) + "/transfers";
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

	/** Enters an asset at Head Office and returns its id. */
	private String asset(String description, String extra) throws Exception {
		return id(asOfficer(post(assets()).content("{\"category\": \"DESKTOP\", \"description\": \"%s\","
			.formatted(description)
				+ " \"locationId\": \"%s\"%s}".formatted(this.headOffice, (extra != null) ? ", " + extra : ""))));
	}

	/** The desktop from the inventory book: AST-0001 when it is the first asset entered. */
	private String desktop() throws Exception {
		return asset("Dell OptiPlex 3080", "\"inventoryNumber\": \"BOR/INV/2021/0456\", \"serialNumber\": \"7XK2M93\"");
	}

	private static String repair(String title, String extra) {
		return "{\"type\": \"EQUIPMENT_REPAIR\", \"category\": \"COMPUTER\", \"title\": \"%s\","
			.formatted(title) + " \"description\": \"It does not start.\"%s}".formatted((extra != null) ? ", " + extra : "");
	}

	private static String about(String assetId) {
		return "\"assetId\": \"" + assetId + "\"";
	}

	private static String correction(String extra, int version) {
		return "{\"category\": \"COMPUTER\", \"priority\": \"NORMAL\", \"title\": \"Corrected\","
				+ " \"description\": \"It does not start.\"%s, \"version\": %d}".formatted((extra != null) ? ", " + extra : "",
						version);
	}

	private static String inside(String locationId) {
		return "{\"locationId\": \"" + locationId + "\"}";
	}

	private static String outside(String place) {
		return "{\"place\": \"" + place + "\"}";
	}

	private static String journey(String from, String to, String extra) {
		return "{\"reason\": \"For repair.\", \"from\": %s, \"to\": %s%s}".formatted(from, to,
				(extra != null) ? ", " + extra : "");
	}

	private ResultActions dispatch(String transferId) throws Exception {
		return asOfficer(put(transfers() + "/" + transferId + "/dispatch").content("""
				{"dispatchedOn": "%s", "handedOverBy": "K. Perera", "carriedBy": "S. Bandara (driver)"}
				""".formatted(TODAY)));
	}

	private ResultActions receive(String transferId) throws Exception {
		return asOfficer(put(transfers() + "/" + transferId + "/receipt")
			.content("{\"receivedOn\": \"%s\", \"receivedBy\": \"N. Silva\"}".formatted(TODAY)));
	}

	private ResultActions give(String assetId, String body) throws Exception {
		return asOfficer(put(assets() + "/" + assetId + "/assignment").content(body));
	}

	private ResultActions dispose(String assetId) throws Exception {
		return asOfficer(post(assets() + "/" + assetId + "/dispose").content("""
				{"disposedOn": "%s", "method": "CONDEMNED", "reason": "Beyond economical repair."}
				""".formatted(TODAY)));
	}

	// --- cases that name an asset ------------------------------------------------------------

	@Test
	void aCaseThatNamesAnAssetDescribesItAsTheRegisterDidThen() throws Exception {
		String desktop = desktop();
		String laptop = asset("Dell Latitude 5420", "\"serialNumber\": \"5CG1234XYZ\"");
		String monitor = asset("Dell 24 inch monitor", null);

		// What is typed about the equipment gives way to what the register says.
		String caseId = id(asOfficer(post(cases()).content(repair("Desktop will not start", about(desktop)
				+ ", \"equipmentDescription\": \"Some computer\", \"equipmentIdentifier\": \"unknown\""))));
		String url = cases() + "/" + caseId;
		asOfficer(get(url)).andExpect(jsonPath("$.asset.id").value(desktop))
			.andExpect(jsonPath("$.asset.assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.equipmentDescription").value("Dell OptiPlex 3080"))
			.andExpect(jsonPath("$.equipmentIdentifier").value("BOR/INV/2021/0456"));
		// A piece that is not in the inventory book yet is quoted by its serial number, or by nothing.
		asOfficer(post(cases()).content(repair("Laptop", about(laptop)))).andExpect(status().isCreated())
			.andExpect(jsonPath("$.equipmentIdentifier").value("5CG1234XYZ"));
		asOfficer(post(cases()).content(repair("Monitor", about(monitor)))).andExpect(status().isCreated())
			.andExpect(jsonPath("$.equipmentDescription").value("Dell 24 inch monitor"))
			.andExpect(jsonPath("$.equipmentIdentifier").doesNotExist());
		// Equipment that is not in the register is still described in words.
		asOfficer(post(cases()).content(repair("A borrowed projector", "\"equipmentDescription\": \"Epson EB-X06\"")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.asset").doesNotExist())
			.andExpect(jsonPath("$.equipmentDescription").value("Epson EB-X06"));

		// The case goes on saying what was true when the asset was named.
		asOfficer(put(assets() + "/" + desktop).content("""
				{"category": "DESKTOP", "description": "Dell OptiPlex 3080 Micro", "inventoryNumber": "BOR/INV/2021/0999",
				 "version": 0}
				""")).andExpect(status().isOk());
		asOfficer(get(url)).andExpect(jsonPath("$.equipmentDescription").value("Dell OptiPlex 3080"))
			.andExpect(jsonPath("$.equipmentIdentifier").value("BOR/INV/2021/0456"))
			.andExpect(jsonPath("$.asset.assetNumber").value("AST-0001"));

		asOfficer(get(cases()).param("assetId", desktop))
			.andExpect(jsonPath("$.content[*].title", contains("Desktop will not start")))
			.andExpect(jsonPath("$.content[0].asset.assetNumber").value("AST-0001"));
		asOfficer(get(cases()).param("assetId", UUID.randomUUID().toString()))
			.andExpect(jsonPath("$.content", hasSize(0)));
	}

	@Test
	void staffNameOnlyTheEquipmentTheyHoldAndManagersTheirDepartments() throws Exception {
		String desktop = desktop();
		String printer = asset("HP LaserJet Pro M404", null);
		String other = asset("Somebody else's laptop", null);
		JoinedMember manager = join(this.a, "Head of Finance", this.finance, "DEPARTMENT_MANAGER");
		JoinedMember elsewhere = join(this.a, "Head of Administration",
				department(this.a, "ADM", "Administration Division"), "DEPARTMENT_MANAGER");

		// What is in the register is not Sunil's to know of until it is given to him.
		as(this.sunil.session(), post(cases()).content(repair("My computer", about(desktop))))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		give(desktop, "{\"holderMembershipId\": \"%s\"}".formatted(this.sunil.membershipId())).andExpect(status().isOk());
		give(printer, "{\"departmentId\": \"%s\"}".formatted(this.finance)).andExpect(status().isOk());

		as(this.sunil.session(), post(cases()).content(repair("My computer", about(desktop))))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.asset.assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.equipmentDescription").value("Dell OptiPlex 3080"));
		// The division's printer has no one's name on it: it is for the manager to report.
		as(this.sunil.session(), post(cases()).content(repair("Our printer", about(printer))))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		as(manager.session(), post(cases()).content(repair("Our printer", about(printer))))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.asset.assetNumber").value("AST-0002"));
		as(elsewhere.session(), post(cases()).content(repair("Their printer", about(printer))))
			.andExpect(status().isNotFound());
		for (MockHttpSession session : new MockHttpSession[] { this.sunil.session(), manager.session() }) {
			as(session, post(cases()).content(repair("Not mine", about(other)))).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("asset.not-found"));
		}
		// Those who see the register name anything in it.
		asOfficer(post(cases()).content(repair("Found broken in the store", about(other))))
			.andExpect(status().isCreated());
		asOfficer(post(cases()).content(repair("No such asset", about(UUID.randomUUID().toString()))))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		asOfficer(post(cases()).content(repair("Not an id", "\"assetId\": \"AST-0001\"")))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));
		// Nothing was reported by the attempts that were refused.
		as(this.sunil.session(), get(cases())).andExpect(jsonPath("$.content[*].title", contains("My computer")));
	}

	@Test
	void anAssetThatHasLeftOrWasAMistakeIsNotNamedOnNewCases() throws Exception {
		String gone = desktop();
		String mistake = asset("Entered twice", null);
		String kept = id(asOfficer(post(cases()).content(repair("Reported while it was here", about(gone)))));
		dispose(gone).andExpect(status().isOk());
		asOfficer(post(assets() + "/" + mistake + "/withdraw").content("{\"reason\": \"Entered twice\"}"))
			.andExpect(status().isOk());

		asOfficer(post(cases()).content(repair("Too late", about(gone)))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.disposed"));
		asOfficer(post(cases()).content(repair("Never was", about(mistake)))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.withdrawn"));

		// A case that already names it goes on naming it, and can still be corrected.
		asOfficer(put(cases() + "/" + kept).content(correction(about(gone), 0))).andExpect(status().isOk())
			.andExpect(jsonPath("$.title").value("Corrected"))
			.andExpect(jsonPath("$.asset.id").value(gone))
			.andExpect(jsonPath("$.equipmentDescription").value("Dell OptiPlex 3080"));
	}

	@Test
	void correctingACaseKeepsTheCopyNamesAnotherAssetOrGoesBackToWords() throws Exception {
		String desktop = desktop();
		String laptop = asset("Dell Latitude 5420", "\"serialNumber\": \"5CG1234XYZ\"");
		String url = cases() + "/" + id(asOfficer(post(cases()).content(repair("Will not start", about(desktop)))));

		// While it names the same asset, what the case says of it is the register's and not typed.
		asOfficer(put(url).content(correction(about(desktop) + ", \"equipmentDescription\": \"Typed over\"", 0)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.asset.id").value(desktop))
			.andExpect(jsonPath("$.equipmentDescription").value("Dell OptiPlex 3080"))
			.andExpect(jsonPath("$.equipmentIdentifier").value("BOR/INV/2021/0456"));
		// It was the laptop all along.
		int version = read(asOfficer(get(url)), "$.version");
		asOfficer(put(url).content(correction(about(laptop) + ", \"equipmentDescription\": \"Dell OptiPlex 3080\"", version)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.asset.id").value(laptop))
			.andExpect(jsonPath("$.asset.assetNumber").value("AST-0002"))
			.andExpect(jsonPath("$.equipmentDescription").value("Dell Latitude 5420"))
			.andExpect(jsonPath("$.equipmentIdentifier").value("5CG1234XYZ"));
		// It was not in the register at all.
		version = read(asOfficer(get(url)), "$.version");
		asOfficer(put(url).content(correction("\"equipmentDescription\": \"A visitor's laptop\"", version)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.asset").doesNotExist())
			.andExpect(jsonPath("$.equipmentDescription").value("A visitor's laptop"))
			.andExpect(jsonPath("$.equipmentIdentifier").doesNotExist());
		// A newly named asset is checked like on a new case.
		version = read(asOfficer(get(url)), "$.version");
		asOfficer(put(url).content(correction(about(UUID.randomUUID().toString()), version)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		asOfficer(get(url)).andExpect(jsonPath("$.asset").doesNotExist());
		asOfficer(get(url + "/timeline")).andExpect(jsonPath("$.content[*].type", hasItem("DETAILS_CHANGED")));
	}

	// --- transfers that name an asset --------------------------------------------------------

	@Test
	void anAssetFollowsTheTransferThatCarriesIt() throws Exception {
		String desktop = desktop();
		String assetUrl = assets() + "/" + desktop;

		ResultActions requested = asOfficer(post(transfers()).content(journey(inside(this.headOffice),
				inside(this.polonnaruwa), about(desktop) + ", \"itemDescription\": \"Some computer\"")));
		String transferId = id(requested);
		String number = read(requested, "$.transferNumber");
		requested.andExpect(jsonPath("$.asset.id").value(desktop))
			.andExpect(jsonPath("$.asset.assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.itemDescription").value("Dell OptiPlex 3080"))
			.andExpect(jsonPath("$.itemIdentifier").value("BOR/INV/2021/0456"));
		// Asking for a move moves nothing.
		asOfficer(get(assetUrl)).andExpect(jsonPath("$.away").doesNotExist())
			.andExpect(jsonPath("$.location.code").value("HO"));

		dispatch(transferId).andExpect(status().isOk());
		asOfficer(get(assetUrl)).andExpect(jsonPath("$.away.state").value("IN_TRANSIT"))
			.andExpect(jsonPath("$.away.place").value("Polonnaruwa Rehabilitation Centre"))
			.andExpect(jsonPath("$.away.reference").value(number))
			// Where it is kept does not change until it is there.
			.andExpect(jsonPath("$.location.code").value("HO"))
			.andExpect(jsonPath("$.status").value("IN_STORE"));
		asOfficer(get(assets())).andExpect(jsonPath("$.content[0].away.state").value("IN_TRANSIT"));

		receive(transferId).andExpect(status().isOk());
		asOfficer(get(assetUrl)).andExpect(jsonPath("$.away").doesNotExist())
			.andExpect(jsonPath("$.location.code").value("POL"))
			.andExpect(jsonPath("$.location.name").value("Polonnaruwa Rehabilitation Centre"));

		asOfficer(get(assetUrl + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("REGISTERED", "DISPATCHED", "RECEIVED")))
			.andExpect(jsonPath("$.content[1].actor.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.content[1].note")
				.value("Left Head Office for Polonnaruwa Rehabilitation Centre with " + number))
			.andExpect(jsonPath("$.content[2].note")
				.value("Arrived at Polonnaruwa Rehabilitation Centre from Head Office with " + number));
		// Correcting what was recorded about the journey says nothing new to the asset.
		asOfficer(put(transfers() + "/" + transferId + "/receipt")
			.content("{\"receivedOn\": \"%s\", \"receivedBy\": \"R. Dias\"}".formatted(TODAY))).andExpect(status().isOk());
		asOfficer(get(assetUrl + "/history")).andExpect(jsonPath("$.content", hasSize(3)));

		asOfficer(get(transfers()).param("assetId", desktop))
			.andExpect(jsonPath("$.content[*].transferNumber", contains(number)));
		asOfficer(get(transfers()).param("assetId", UUID.randomUUID().toString()))
			.andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(assets()).param("locationId", this.polonnaruwa)).andExpect(jsonPath("$.content", hasSize(1)));
	}

	@Test
	void anAssetSentToAnOutsidePlaceIsShownThereUntilItComesBack() throws Exception {
		String desktop = desktop();
		String assetUrl = assets() + "/" + desktop;
		give(desktop, "{\"holderMembershipId\": \"%s\"}".formatted(this.sunil.membershipId())).andExpect(status().isOk());
		ResultActions requested = asOfficer(
				post(transfers()).content(journey(inside(this.headOffice), outside(SHOP), about(desktop))));
		String out = id(requested);
		String outNumber = read(requested, "$.transferNumber");

		dispatch(out).andExpect(status().isOk());
		asOfficer(get(assetUrl)).andExpect(jsonPath("$.away.state").value("IN_TRANSIT"))
			.andExpect(jsonPath("$.away.place").value(SHOP));
		receive(out).andExpect(status().isOk());
		asOfficer(get(assetUrl)).andExpect(jsonPath("$.away.state").value("OUTSIDE"))
			.andExpect(jsonPath("$.away.place").value(SHOP))
			.andExpect(jsonPath("$.away.reference").value(outNumber))
			// It still belongs at Head Office, and it is still Sunil's.
			.andExpect(jsonPath("$.location.code").value("HO"))
			.andExpect(jsonPath("$.assignment.holder.name").value("Sunil Fernando"))
			.andExpect(jsonPath("$.status").value("IN_USE"));
		// Sunil sees where his computer has gone.
		as(this.sunil.session(), get(assets() + "/mine")).andExpect(jsonPath("$[0].away.state").value("OUTSIDE"))
			.andExpect(jsonPath("$[0].away.place").value(SHOP));

		// The way back carries the same asset.
		ResultActions back = asOfficer(post(transfers() + "/" + out + "/return").content("{\"reason\": \"Repaired.\"}"));
		String in = id(back);
		String inNumber = read(back, "$.transferNumber");
		back.andExpect(jsonPath("$.asset.id").value(desktop));
		asOfficer(get(assetUrl)).andExpect(jsonPath("$.away.state").value("OUTSIDE"));
		dispatch(in).andExpect(status().isOk());
		asOfficer(get(assetUrl)).andExpect(jsonPath("$.away.state").value("IN_TRANSIT"))
			.andExpect(jsonPath("$.away.place").value("Head Office"))
			.andExpect(jsonPath("$.away.reference").value(inNumber));
		receive(in).andExpect(status().isOk());
		asOfficer(get(assetUrl)).andExpect(jsonPath("$.away").doesNotExist())
			.andExpect(jsonPath("$.location.code").value("HO"));
		as(this.sunil.session(), get(assets() + "/mine")).andExpect(jsonPath("$[0].away").doesNotExist());

		asOfficer(get(assetUrl + "/history"))
			.andExpect(jsonPath("$.content[*].type",
					contains("REGISTERED", "ASSIGNED", "DISPATCHED", "RECEIVED", "DISPATCHED", "RECEIVED")))
			.andExpect(jsonPath("$.content[3].note").value("Arrived at " + SHOP + " from Head Office with " + outNumber))
			.andExpect(jsonPath("$.content[4].note").value("Left " + SHOP + " for Head Office with " + inNumber));
	}

	@Test
	void aTransferForACaseMovesTheAssetTheCaseNames() throws Exception {
		String desktop = desktop();
		String caseId = id(asOfficer(post(cases()).content(repair("Will not start", about(desktop)))));
		// The asset has been corrected since the case copied it: the transfer copies it as it is now.
		asOfficer(put(assets() + "/" + desktop).content("""
				{"category": "DESKTOP", "description": "Dell OptiPlex 3080 Micro", "inventoryNumber": "BOR/INV/2021/0456",
				 "version": 0}
				""")).andExpect(status().isOk());

		ResultActions requested = asOfficer(post(transfers()).content(
				journey(inside(this.headOffice), outside(SHOP), "\"caseId\": \"" + caseId + "\"")));
		String transferId = id(requested);
		requested.andExpect(jsonPath("$.asset.id").value(desktop))
			.andExpect(jsonPath("$.itemDescription").value("Dell OptiPlex 3080 Micro"))
			.andExpect(jsonPath("$.itemIdentifier").value("BOR/INV/2021/0456"))
			.andExpect(jsonPath("$.linkedCase.id").value(caseId));
		// Those who follow the case see which asset is travelling.
		asOfficer(get(cases() + "/" + caseId + "/transfers")).andExpect(jsonPath("$[0].asset.assetNumber").value("AST-0001"));
		dispatch(transferId).andExpect(status().isOk());
		asOfficer(get(assets() + "/" + desktop)).andExpect(jsonPath("$.away.state").value("IN_TRANSIT"));

		// An item that is described is taken as written, and moves no asset.
		asOfficer(post(transfers()).content(journey(inside(this.headOffice), inside(this.polonnaruwa),
				"\"caseId\": \"" + caseId + "\", \"itemDescription\": \"Its keyboard\"")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.asset").doesNotExist())
			.andExpect(jsonPath("$.itemDescription").value("Its keyboard"));
	}

	@Test
	void aCaseWhoseAssetHasLeftTheRegisterLendsItsTransferOnlyItsWords() throws Exception {
		String desktop = desktop();
		String caseId = id(asOfficer(post(cases()).content(repair("Will not start", about(desktop)))));
		dispose(desktop).andExpect(status().isOk());

		asOfficer(post(transfers()).content(
				journey(inside(this.headOffice), outside("Scrap yard"), "\"caseId\": \"" + caseId + "\"")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.asset").doesNotExist())
			.andExpect(jsonPath("$.itemDescription").value("Dell OptiPlex 3080"))
			.andExpect(jsonPath("$.itemIdentifier").value("BOR/INV/2021/0456"));
		// Naming it outright is refused, like on a case.
		asOfficer(post(transfers()).content(journey(inside(this.headOffice), outside("Scrap yard"), about(desktop))))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.disposed"));
		asOfficer(post(transfers()).content(
				journey(inside(this.headOffice), outside("Scrap yard"), about(UUID.randomUUID().toString()))))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
	}

	@Test
	void theAssetATransferNamesCanChangeUntilTheItemLeaves() throws Exception {
		String desktop = desktop();
		String laptop = asset("Dell Latitude 5420", "\"serialNumber\": \"5CG1234XYZ\"");
		String url = transfers() + "/" + id(asOfficer(post(transfers()).content(
				journey(inside(this.headOffice), inside(this.polonnaruwa), "\"itemDescription\": \"A computer\""))));
		String route = "\"reason\": \"For repair.\", \"from\": %s, \"to\": %s".formatted(inside(this.headOffice),
				inside(this.polonnaruwa));

		// Named afterwards: what was typed gives way to the register.
		asOfficer(put(url).content("{\"itemDescription\": \"A computer\", %s, %s, \"version\": 0}".formatted(route,
				about(desktop))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.asset.assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.itemDescription").value("Dell OptiPlex 3080"))
			.andExpect(jsonPath("$.itemIdentifier").value("BOR/INV/2021/0456"));
		// The same asset again, with other words typed: the copy stays.
		int version = read(asOfficer(get(url)), "$.version");
		asOfficer(put(url).content("{\"itemDescription\": \"Typed over\", %s, %s, \"version\": %d}".formatted(route,
				about(desktop), version)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.itemDescription").value("Dell OptiPlex 3080"));
		version = read(asOfficer(get(url)), "$.version");
		asOfficer(put(url).content("{\"itemDescription\": \"x\", %s, %s, \"version\": %d}".formatted(route, about(laptop),
				version)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.asset.assetNumber").value("AST-0002"))
			.andExpect(jsonPath("$.itemDescription").value("Dell Latitude 5420"));
		asOfficer(get(url + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("REQUESTED", "DETAILS_CHANGED", "DETAILS_CHANGED")))
			.andExpect(jsonPath("$.content[1].note").value("Asset: (none) → AST-0001; Item: A computer → Dell OptiPlex 3080;"
					+ " Serial or inventory number: (none) → BOR/INV/2021/0456"))
			.andExpect(jsonPath("$.content[2].note").value("Asset: AST-0001 → AST-0002; Item: Dell OptiPlex 3080 → Dell"
					+ " Latitude 5420; Serial or inventory number: BOR/INV/2021/0456 → 5CG1234XYZ"));

		// Once it has left, the asset has been following it and is a fact.
		String transferId = url.substring(url.lastIndexOf('/') + 1);
		dispatch(transferId).andExpect(status().isOk());
		version = read(asOfficer(get(url)), "$.version");
		for (String other : new String[] { about(desktop), "\"assetId\": null" }) {
			asOfficer(put(url).content(
					"{\"itemDescription\": \"Dell Latitude 5420\", %s, %s, \"version\": %d}".formatted(route, other, version)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("transfer.asset-fixed"));
		}
		asOfficer(put(url).content("{\"itemDescription\": \"x\", \"accessories\": \"Charger\", %s, %s, \"version\": %d}"
			.formatted(route, about(laptop), version)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accessories").value("Charger"))
			.andExpect(jsonPath("$.asset.assetNumber").value("AST-0002"));
		// Only the laptop went anywhere.
		asOfficer(get(assets() + "/" + desktop)).andExpect(jsonPath("$.away").doesNotExist());
		asOfficer(get(assets() + "/" + desktop + "/history")).andExpect(jsonPath("$.content", hasSize(1)));
		asOfficer(get(assets() + "/" + laptop)).andExpect(jsonPath("$.away.state").value("IN_TRANSIT"));
	}

	@Test
	void aTransferEnteredByMistakeNoLongerKeepsTheAssetAway() throws Exception {
		String desktop = desktop();
		String assetUrl = assets() + "/" + desktop;
		String neverLeft = id(asOfficer(
				post(transfers()).content(journey(inside(this.headOffice), outside(SHOP), about(desktop)))));
		ResultActions requested = asOfficer(
				post(transfers()).content(journey(inside(this.headOffice), outside(SHOP), about(desktop))));
		String left = id(requested);
		String number = read(requested, "$.transferNumber");

		// A transfer whose item never left told the asset nothing, so it has nothing to take back.
		asOfficer(post(transfers() + "/" + neverLeft + "/withdraw").content("{\"reason\": \"Entered twice\"}"))
			.andExpect(status().isOk());
		asOfficer(get(assetUrl + "/history")).andExpect(jsonPath("$.content", hasSize(1)));

		dispatch(left).andExpect(status().isOk());
		asOfficer(get(assetUrl)).andExpect(jsonPath("$.away.state").value("IN_TRANSIT"));
		asOfficer(post(transfers() + "/" + left + "/withdraw").content("{\"reason\": \"It never went\"}"))
			.andExpect(status().isOk());

		asOfficer(get(assetUrl)).andExpect(jsonPath("$.away").doesNotExist())
			.andExpect(jsonPath("$.location.code").value("HO"));
		asOfficer(get(assetUrl + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("REGISTERED", "DISPATCHED", "TRANSFER_WITHDRAWN")))
			.andExpect(jsonPath("$.content[2].note").value(number
					+ " was entered by mistake. Where this asset is kept was left as it stands; check that it is right."));
	}

	@Test
	void whereAnArrivedAssetIsKeptIsLeftForTheRegisterToPutRight() throws Exception {
		String desktop = desktop();
		String assetUrl = assets() + "/" + desktop;
		String transferId = id(asOfficer(
				post(transfers()).content(journey(inside(this.headOffice), inside(this.polonnaruwa), about(desktop)))));
		dispatch(transferId).andExpect(status().isOk());
		receive(transferId).andExpect(status().isOk());

		asOfficer(post(transfers() + "/" + transferId + "/withdraw").content("{\"reason\": \"Wrong computer\"}"))
			.andExpect(status().isOk());

		// The register does not guess where it really is.
		asOfficer(get(assetUrl)).andExpect(jsonPath("$.location.code").value("POL"))
			.andExpect(jsonPath("$.away").doesNotExist());
		asOfficer(get(assetUrl + "/history")).andExpect(
				jsonPath("$.content[*].type", contains("REGISTERED", "DISPATCHED", "RECEIVED", "TRANSFER_WITHDRAWN")));
		asOfficer(put(assetUrl + "/location")
			.content("{\"locationId\": \"%s\", \"note\": \"It never left\"}".formatted(this.headOffice)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.location.code").value("HO"));
	}

	@Test
	void whoeverKeepsTheRegisterHasTheLastWordOnWhereAnAssetIs() throws Exception {
		String desktop = desktop();
		String laptop = asset("Dell Latitude 5420", null);
		ResultActions toShop = asOfficer(
				post(transfers()).content(journey(inside(this.headOffice), outside(SHOP), about(desktop))));
		String shopNumber = read(toShop, "$.transferNumber");
		dispatch(id(toShop)).andExpect(status().isOk());
		receive(read(toShop, "$.id")).andExpect(status().isOk());
		ResultActions toCentre = asOfficer(
				post(transfers()).content(journey(inside(this.headOffice), outside("Courier depot"), about(laptop))));
		String centreNumber = read(toCentre, "$.transferNumber");
		dispatch(id(toCentre)).andExpect(status().isOk());

		// The desktop was collected by hand: it is back where it is kept.
		asOfficer(put(assets() + "/" + desktop + "/location")
			.content("{\"locationId\": \"%s\", \"note\": \"Collected by hand\"}".formatted(this.headOffice)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.away").doesNotExist())
			.andExpect(jsonPath("$.location.code").value("HO"));
		asOfficer(get(assets() + "/" + desktop + "/history?sort=occurredAt,desc&size=1"))
			.andExpect(jsonPath("$.content[0].type").value("MOVED"))
			.andExpect(jsonPath("$.content[0].note")
				.value("Back at Head Office (was shown as at " + SHOP + " with " + shopNumber + "). Collected by hand"));
		// The laptop turned up at Polonnaruwa instead.
		asOfficer(put(assets() + "/" + laptop + "/location")
			.content("{\"locationId\": \"%s\"}".formatted(this.polonnaruwa)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.away").doesNotExist())
			.andExpect(jsonPath("$.location.code").value("POL"));
		asOfficer(get(assets() + "/" + laptop + "/history?sort=occurredAt,desc&size=1"))
			.andExpect(jsonPath("$.content[0].note").value("Head Office → Polonnaruwa Rehabilitation Centre (was shown as"
					+ " on its way to Courier depot with " + centreNumber + ")"));
	}

	@Test
	void anAssetThatHasLeftForGoodIsNotMovedByItsTransfersOrShownAway() throws Exception {
		String desktop = desktop();
		String assetUrl = assets() + "/" + desktop;
		String waiting = id(asOfficer(
				post(transfers()).content(journey(inside(this.headOffice), inside(this.polonnaruwa), about(desktop)))));
		String away = id(asOfficer(
				post(transfers()).content(journey(inside(this.headOffice), outside(SHOP), about(desktop)))));
		dispatch(away).andExpect(status().isOk());
		asOfficer(get(assetUrl)).andExpect(jsonPath("$.away.state").value("IN_TRANSIT"));

		// Lost on the way.
		dispose(desktop).andExpect(status().isOk()).andExpect(jsonPath("$.away").doesNotExist());

		// What happens to its transfers afterwards is recorded on them, and leaves its entry alone.
		receive(away).andExpect(status().isOk());
		dispatch(waiting).andExpect(status().isOk());
		receive(waiting).andExpect(status().isOk());
		asOfficer(post(transfers() + "/" + waiting + "/withdraw").content("{\"reason\": \"It was gone\"}"))
			.andExpect(status().isOk());
		asOfficer(get(assetUrl)).andExpect(jsonPath("$.status").value("DISPOSED"))
			.andExpect(jsonPath("$.away").doesNotExist())
			.andExpect(jsonPath("$.location.code").value("HO"));
		asOfficer(get(assetUrl + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("REGISTERED", "DISPATCHED", "DISPOSED")));
	}

	// --- keeping institutions apart ----------------------------------------------------------

	@Test
	void anotherInstitutionsAssetsCannotBeNamedOrFound() throws Exception {
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		String officeOfB = location(this.b, "HO", "B's office");
		String desktop = desktop();
		String caseOfA = id(asOfficer(post(cases()).content(repair("A's case", about(desktop)))));
		dispatch(id(asOfficer(
				post(transfers()).content(journey(inside(this.headOffice), inside(this.polonnaruwa), about(desktop))))))
			.andExpect(status().isOk());

		as(officerOfB.session(), post(base(this.b) + "/cases").content(repair("B's case about A's computer", about(desktop))))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		as(officerOfB.session(),
				post(base(this.b) + "/transfers").content(journey(inside(officeOfB), outside(SHOP), about(desktop))))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		String caseOfB = id(as(officerOfB.session(), post(base(this.b) + "/cases").content(repair("B's own case", null))));
		as(officerOfB.session(), put(base(this.b) + "/cases/" + caseOfB).content(correction(about(desktop), 0)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		as(officerOfB.session(), get(base(this.b) + "/cases").param("assetId", desktop))
			.andExpect(jsonPath("$.content", hasSize(0)));
		as(officerOfB.session(), get(base(this.b) + "/transfers").param("assetId", desktop))
			.andExpect(jsonPath("$.content", hasSize(0)));
		as(officerOfB.session(), get(cases()).param("assetId", desktop)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));

		asOfficer(get(cases() + "/" + caseOfA)).andExpect(jsonPath("$.asset.id").value(desktop));
		asOfficer(get(assets() + "/" + desktop)).andExpect(jsonPath("$.away.state").value("IN_TRANSIT"));
	}

	/** The rules of naming an asset and of being away hold even for SQL that skips the application. */
	@Test
	void theDatabaseHoldsTheRulesOfNamingAssetsAndOfBeingAwayItself() throws Exception {
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		String officeOfB = location(this.b, "HO", "B's office");
		UUID desktop = UUID.fromString(desktop());
		UUID gone = UUID.fromString(asset("Already disposed of", null));
		dispose(gone.toString()).andExpect(status().isOk());
		UUID caseOfA = UUID.fromString(id(asOfficer(post(cases()).content(repair("Words only", null)))));
		UUID caseOfB = UUID
			.fromString(id(as(officerOfB.session(), post(base(this.b) + "/cases").content(repair("B's own case", null)))));
		UUID transferOfB = UUID.fromString(id(as(officerOfB.session(), post(base(this.b) + "/transfers")
			.content(journey(inside(officeOfB), outside(SHOP), "\"itemDescription\": \"B's printer\"")))));

		// A case or transfer of B cannot name an asset of A, even with plain SQL.
		refusedIn(this.b, "UPDATE service_case SET asset_id = ?, equipment_description = 'Taken' WHERE id = ?",
				"fk_service_case_asset", desktop, caseOfB);
		refusedIn(this.b, "UPDATE equipment_transfer SET asset_id = ? WHERE id = ?", "fk_equipment_transfer_asset",
				desktop, transferOfB);
		// A case that names an asset also describes it.
		refusedIn(this.a, "UPDATE service_case SET asset_id = ? WHERE id = ?", "ck_service_case_asset_described",
				desktop, caseOfA);
		// Away is a state, a place and the record that says so, all or none, and only for an open entry.
		refusedIn(this.a, "UPDATE asset SET away_state = 'IN_TRANSIT' WHERE id = ?", "ck_asset_away", desktop);
		refusedIn(this.a, "UPDATE asset SET away_place = 'Somewhere', away_reference = 'TR-1' WHERE id = ?",
				"ck_asset_away", desktop);
		refusedIn(this.a,
				"UPDATE asset SET away_state = 'LOST', away_place = 'Somewhere', away_reference = 'TR-1' WHERE id = ?",
				"ck_asset_away", desktop);
		refusedIn(this.a,
				"UPDATE asset SET away_state = 'OUTSIDE', away_place = '  ', away_reference = 'TR-1' WHERE id = ?",
				"ck_asset_away", desktop);
		refusedIn(this.a,
				"UPDATE asset SET away_state = 'OUTSIDE', away_place = 'Somewhere', away_reference = '' WHERE id = ?",
				"ck_asset_away", desktop);
		refusedIn(this.a,
				"UPDATE asset SET away_state = 'OUTSIDE', away_place = 'Somewhere', away_reference = 'TR-1' WHERE id = ?",
				"ck_asset_away", gone);
		// Said properly, it is accepted: the rule is not simply refusing everything.
		Assertions
			.assertThat(TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> this.jdbcTemplate.update(
					"UPDATE asset SET away_state = 'OUTSIDE', away_place = 'Somewhere', away_reference = 'TR-1' WHERE id = ?",
					desktop)))
			.isEqualTo(1);
		asOfficer(get(assets() + "/" + desktop)).andExpect(jsonPath("$.away.place").value("Somewhere"));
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
