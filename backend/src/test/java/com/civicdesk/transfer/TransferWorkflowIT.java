package com.civicdesk.transfer;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.Institution;
import com.civicdesk.TestInstitutions.JoinedMember;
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
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Following a transfer from dispatch to receipt, calling one off, and transfers that belong to
 * cases, end to end. The first test is the journey the project began with: the broken computer
 * travelling from the Polonnaruwa centre to Head Office, with its case following along.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class TransferWorkflowIT {

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Colombo"));

	private static final int YEAR = TODAY.getYear();

	private static final String TR1 = "TR-" + YEAR + "-0001";

	private static final String COMPUTER = TR1 + ": Dell OptiPlex desktop (BOR/INV/2021/0456)";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private Institution a;

	private JoinedMember staff;

	private JoinedMember officer;

	private String headOffice;

	private String polonnaruwa;

	@BeforeEach
	void anInstitutionWithStaffAnItOfficerAndTwoLocations() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		this.headOffice = location(this.a, "HO", "Head Office");
		this.polonnaruwa = location(this.a, "POL", "Polonnaruwa Rehabilitation Centre");
	}

	private static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	private String transfers() {
		return base(this.a) + "/transfers";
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

	private static String id(ResultActions created) throws Exception {
		return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
				"$.id");
	}

	private String location(Institution institution, String code, String name) throws Exception {
		return id(as(institution.administrator().session(), post(base(institution) + "/locations")
			.content("{\"code\": \"%s\", \"name\": \"%s\", \"type\": \"CENTRE\"}".formatted(code, name))));
	}

	/** A repair case about the Dell desktop, reported by the given member. */
	private String reportCase(Institution institution, MockHttpSession session, String title) throws Exception {
		return id(as(session, post(base(institution) + "/cases").content("""
				{"type": "EQUIPMENT_REPAIR", "category": "COMPUTER", "title": "%s", "description": "No power light.",
				 "equipmentDescription": "Dell OptiPlex desktop", "equipmentIdentifier": "BOR/INV/2021/0456"}
				""".formatted(title))));
	}

	private String reportCase(String title) throws Exception {
		return reportCase(this.a, this.staff.session(), title);
	}

	private void moveCase(String caseId, String... stages) throws Exception {
		for (String stage : stages) {
			asOfficer(post(cases() + "/" + caseId + "/status").content("{\"status\": \"%s\"}".formatted(stage)))
				.andExpect(status().isOk());
		}
	}

	/** A transfer from Polonnaruwa to Head Office, with anything extra written as JSON members. */
	private String toHeadOffice(String extra) {
		return """
				{"reason": "For inspection at Head Office.", "from": {"locationId": "%s"}, "to": {"locationId": "%s"}%s}
				""".formatted(this.polonnaruwa, this.headOffice, (extra != null) ? ", " + extra : "");
	}

	private static String item(String description) {
		return "\"itemDescription\": \"" + description + "\"";
	}

	/** Asks for a transfer of the given item that belongs to no case. */
	private String request(String description) throws Exception {
		return id(asOfficer(post(transfers()).content(toHeadOffice(item(description)))));
	}

	/** Asks for the transfer of the equipment the given case is about. */
	private String requestFor(String caseId) throws Exception {
		return id(asOfficer(post(transfers()).content(toHeadOffice("\"caseId\": \"" + caseId + "\""))));
	}

	private ResultActions dispatch(MockHttpSession session, String transferId, LocalDate on, String handedOverBy,
			String carriedBy) throws Exception {
		return as(session, put(transfers() + "/" + transferId + "/dispatch").content("""
				{"dispatchedOn": "%s", "handedOverBy": "%s", "carriedBy": %s}
				""".formatted(on, handedOverBy, (carriedBy != null) ? "\"" + carriedBy + "\"" : "null")));
	}

	private ResultActions dispatch(String transferId, LocalDate on) throws Exception {
		return dispatch(this.officer.session(), transferId, on, "K. Perera", "S. Bandara (driver)");
	}

	private ResultActions receive(MockHttpSession session, String transferId, LocalDate on, String receivedBy)
			throws Exception {
		return as(session, put(transfers() + "/" + transferId + "/receipt")
			.content("{\"receivedOn\": \"%s\", \"receivedBy\": \"%s\"}".formatted(on, receivedBy)));
	}

	private ResultActions receive(String transferId, LocalDate on) throws Exception {
		return receive(this.officer.session(), transferId, on, "N. Silva");
	}

	private ResultActions close(MockHttpSession session, String transferId, String how, String reason)
			throws Exception {
		return as(session,
				post(transfers() + "/" + transferId + "/" + how).content("{\"reason\": \"%s\"}".formatted(reason)));
	}

	private ResultActions cancel(String transferId, String reason) throws Exception {
		return close(this.officer.session(), transferId, "cancel", reason);
	}

	private ResultActions withdraw(String transferId, String reason) throws Exception {
		return close(this.officer.session(), transferId, "withdraw", reason);
	}

	private ResultActions link(MockHttpSession session, String transferId, String caseId) throws Exception {
		return as(session, put(transfers() + "/" + transferId + "/case/" + caseId));
	}

	private ResultActions link(String transferId, String caseId) throws Exception {
		return link(this.officer.session(), transferId, caseId);
	}

	private ResultActions unlink(MockHttpSession session, String transferId) throws Exception {
		return as(session, delete(transfers() + "/" + transferId + "/case"));
	}

	private ResultActions transfersOf(MockHttpSession session, String caseId) throws Exception {
		return as(session, get(cases() + "/" + caseId + "/transfers"));
	}

	private ResultActions timelineOf(String caseId) throws Exception {
		return asOfficer(get(cases() + "/" + caseId + "/timeline"));
	}

	private ResultActions historyOf(String transferId) throws Exception {
		return asOfficer(get(transfers() + "/" + transferId + "/history"));
	}

	private ResultActions caseOf(String caseId) throws Exception {
		return asOfficer(get(cases() + "/" + caseId));
	}

	// --- the Polonnaruwa computer -----------------------------------------------------------

	@Test
	void theComputerIsFollowedFromPolonnaruwaToHeadOfficeAndItsCaseFollowsIt() throws Exception {
		String caseId = reportCase("Desktop computer will not start");
		// Head Office has written for the computer, and the centre is getting it ready.
		moveCase(caseId, "LETTER_PREPARED", "AWAITING_TRANSFER");
		String route = "from Polonnaruwa Rehabilitation Centre to Head Office";

		// The transfer is asked for under the case, which already says which computer it is.
		String transferId = requestFor(caseId);
		asOfficer(get(transfers() + "/" + transferId)).andExpect(status().isOk())
			.andExpect(jsonPath("$.transferNumber").value(TR1))
			.andExpect(jsonPath("$.status").value("REQUESTED"))
			.andExpect(jsonPath("$.itemDescription").value("Dell OptiPlex desktop"))
			.andExpect(jsonPath("$.itemIdentifier").value("BOR/INV/2021/0456"))
			.andExpect(jsonPath("$.dispatch").doesNotExist())
			.andExpect(jsonPath("$.receipt").doesNotExist())
			.andExpect(jsonPath("$.closedReason").doesNotExist())
			.andExpect(jsonPath("$.linkedCase.id").value(caseId))
			.andExpect(jsonPath("$.linkedCase.caseNumber").value("IT-" + YEAR + "-0001"))
			.andExpect(jsonPath("$.linkedCase.title").value("Desktop computer will not start"))
			.andExpect(jsonPath("$.linkedCase.status").value("AWAITING_TRANSFER"))
			.andExpect(jsonPath("$.whereabouts.state").value("AT_ORIGIN"))
			.andExpect(jsonPath("$.whereabouts.place.name").value("Polonnaruwa Rehabilitation Centre"))
			.andExpect(jsonPath("$.whereabouts.heldBy").doesNotExist())
			.andExpect(jsonPath("$.whereabouts.since").doesNotExist())
			.andExpect(jsonPath("$.whereabouts.summary")
				.value("At Polonnaruwa Rehabilitation Centre. Not yet dispatched to Head Office."))
			.andExpect(jsonPath("$.version").value(0));

		// The centre hands the computer to the driver.
		as(this.officer.session(), put(transfers() + "/" + transferId + "/dispatch").content("""
				{"dispatchedOn": "%s", "handedOverBy": "  K. Perera ", "carriedBy": "S. Bandara (driver)",
				 "note": "Screen cracked at one corner"}
				""".formatted(TODAY.minusDays(2)))).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DISPATCHED"))
			.andExpect(jsonPath("$.dispatch.dispatchedOn").value(TODAY.minusDays(2).toString()))
			.andExpect(jsonPath("$.dispatch.handedOverBy").value("K. Perera"))
			.andExpect(jsonPath("$.dispatch.carriedBy").value("S. Bandara (driver)"))
			.andExpect(jsonPath("$.dispatch.note").value("Screen cracked at one corner"))
			.andExpect(jsonPath("$.whereabouts.state").value("IN_TRANSIT"))
			.andExpect(jsonPath("$.whereabouts.place").doesNotExist())
			.andExpect(jsonPath("$.whereabouts.heldBy").value("S. Bandara (driver)"))
			.andExpect(jsonPath("$.whereabouts.since").value(TODAY.minusDays(2).toString()))
			.andExpect(jsonPath("$.whereabouts.summary")
				.value("On its way " + route + " since " + TODAY.minusDays(2) + ", carried by S. Bandara (driver)."))
			// The case was waiting for exactly this, so it moved on by itself.
			.andExpect(jsonPath("$.linkedCase.status").value("DISPATCHED"))
			.andExpect(jsonPath("$.version").value(1));

		// Head Office takes it in the next day.
		receive(transferId, TODAY.minusDays(1)).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RECEIVED"))
			.andExpect(jsonPath("$.receipt.receivedOn").value(TODAY.minusDays(1).toString()))
			.andExpect(jsonPath("$.receipt.receivedBy").value("N. Silva"))
			.andExpect(jsonPath("$.receipt.note").doesNotExist())
			.andExpect(jsonPath("$.dispatch.handedOverBy").value("K. Perera"))
			.andExpect(jsonPath("$.whereabouts.state").value("AT_DESTINATION"))
			.andExpect(jsonPath("$.whereabouts.place.name").value("Head Office"))
			.andExpect(jsonPath("$.whereabouts.place.code").value("HO"))
			.andExpect(jsonPath("$.whereabouts.heldBy").value("N. Silva"))
			.andExpect(jsonPath("$.whereabouts.since").value(TODAY.minusDays(1).toString()))
			.andExpect(jsonPath("$.whereabouts.summary")
				.value("At Head Office since " + TODAY.minusDays(1) + ", received by N. Silva."))
			.andExpect(jsonPath("$.linkedCase.status").value("RECEIVED"))
			.andExpect(jsonPath("$.version").value(2));

		// The case's own timeline tells the story of the journey, and shows each stage it moved to.
		String left = COMPUTER + ". Dispatched on " + TODAY.minusDays(2) + " " + route
				+ ", handed over by K. Perera, carried by S. Bandara (driver).";
		String arrived = COMPUTER + ". Received on " + TODAY.minusDays(1) + " at Head Office by N. Silva.";
		timelineOf(caseId)
			.andExpect(jsonPath("$.content[*].type",
					contains("REPORTED", "ASSIGNED", "STATUS_CHANGED", "STATUS_CHANGED", "TRANSFER_LINKED",
							"TRANSFER_DISPATCHED", "STATUS_CHANGED", "TRANSFER_RECEIVED", "STATUS_CHANGED")))
			.andExpect(jsonPath("$.content[4].note")
				.value(COMPUTER + ". At Polonnaruwa Rehabilitation Centre. Not yet dispatched to Head Office."))
			.andExpect(jsonPath("$.content[4].actor.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.content[5].note").value(left))
			.andExpect(jsonPath("$.content[6].fromStatus").value("AWAITING_TRANSFER"))
			.andExpect(jsonPath("$.content[6].toStatus").value("DISPATCHED"))
			.andExpect(jsonPath("$.content[6].note").value("Followed the transfer. " + left))
			.andExpect(jsonPath("$.content[6].actor.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.content[7].note").value(arrived))
			.andExpect(jsonPath("$.content[8].fromStatus").value("DISPATCHED"))
			.andExpect(jsonPath("$.content[8].toStatus").value("RECEIVED"))
			.andExpect(jsonPath("$.content[8].note").value("Followed the transfer. " + arrived));
		// And so does the transfer's history.
		historyOf(transferId)
			.andExpect(jsonPath("$.content[*].type", contains("REQUESTED", "CASE_LINKED", "DISPATCHED", "RECEIVED")))
			.andExpect(jsonPath("$.content[1].note").value("IT-" + YEAR + "-0001: Desktop computer will not start"))
			.andExpect(jsonPath("$.content[2].note").value("Dispatched on " + TODAY.minusDays(2)
					+ ", handed over by K. Perera, carried by S. Bandara (driver)"))
			.andExpect(jsonPath("$.content[3].note").value("Received on " + TODAY.minusDays(1) + " by N. Silva"))
			.andExpect(jsonPath("$.content[3].actor.membershipId").value(this.officer.membershipId().toString()));

		// The member of staff who reported the fault can see where their computer is.
		String seenByStaff = transfersOf(this.staff.session(), caseId).andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].id").value(transferId))
			.andExpect(jsonPath("$[0].transferNumber").value(TR1))
			.andExpect(jsonPath("$[0].status").value("RECEIVED"))
			.andExpect(jsonPath("$[0].itemDescription").value("Dell OptiPlex desktop"))
			.andExpect(jsonPath("$[0].from.name").value("Polonnaruwa Rehabilitation Centre"))
			.andExpect(jsonPath("$[0].to.name").value("Head Office"))
			.andExpect(jsonPath("$[0].dispatchedOn").value(TODAY.minusDays(2).toString()))
			.andExpect(jsonPath("$[0].receivedOn").value(TODAY.minusDays(1).toString()))
			.andExpect(jsonPath("$[0].whereabouts.state").value("AT_DESTINATION"))
			.andExpect(jsonPath("$[0].whereabouts.heldBy").value("N. Silva"))
			.andReturn()
			.getResponse()
			.getContentAsString();
		// They are shown the basic facts and nothing else: not the reason, the notes or who asked.
		Map<String, Object> shown = JsonPath.read(seenByStaff, "$[0]");
		assertThat(shown.keySet()).containsExactlyInAnyOrder("id", "transferNumber", "status", "itemDescription",
				"itemIdentifier", "asset", "from", "to", "dispatchedOn", "receivedOn", "returnOf", "whereabouts");
		// The transfers themselves stay closed to them.
		as(this.staff.session(), get(transfers() + "/" + transferId)).andExpect(status().isForbidden());

		// From here the case goes on by hand, as before.
		moveCase(caseId, "UNDER_INSPECTION");
		caseOf(caseId).andExpect(jsonPath("$.status").value("UNDER_INSPECTION"));
	}

	// --- cases follow only when it is their next step -----------------------------------------

	@Test
	void aCaseThatIsNotWaitingForItsEquipmentIsToldButNotMoved() throws Exception {
		// Nobody has written a letter yet: the case is still at its very first stage.
		String caseId = reportCase("Desktop computer will not start");
		String transferId = requestFor(caseId);

		dispatch(transferId, TODAY.minusDays(1)).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DISPATCHED"))
			.andExpect(jsonPath("$.linkedCase.status").value("REPORTED"));
		receive(transferId, TODAY).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RECEIVED"))
			.andExpect(jsonPath("$.linkedCase.status").value("REPORTED"));

		caseOf(caseId).andExpect(jsonPath("$.status").value("REPORTED"))
			.andExpect(jsonPath("$.assignedTo").doesNotExist());
		timelineOf(caseId).andExpect(jsonPath("$.content[*].type",
				contains("REPORTED", "TRANSFER_LINKED", "TRANSFER_DISPATCHED", "TRANSFER_RECEIVED")));
		// The case can still be taken through its stages by hand.
		moveCase(caseId, "LETTER_PREPARED", "AWAITING_TRANSFER", "DISPATCHED", "RECEIVED");
	}

	@Test
	void aCaseFollowsOneStepAtATimeAndIsNeverMovedByALinkAlone() throws Exception {
		String caseId = reportCase("Desktop computer will not start");
		moveCase(caseId, "LETTER_PREPARED", "AWAITING_TRANSFER");
		// The transfer was entered and dispatched before anyone filed it under the case.
		String transferId = request("Dell OptiPlex desktop");
		dispatch(transferId, TODAY.minusDays(1)).andExpect(status().isOk())
			.andExpect(jsonPath("$.linkedCase").doesNotExist());

		link(transferId, caseId).andExpect(status().isOk())
			.andExpect(jsonPath("$.linkedCase.status").value("AWAITING_TRANSFER"));
		// Its arrival is not the case's next step either: the case never heard that it left.
		receive(transferId, TODAY).andExpect(status().isOk())
			.andExpect(jsonPath("$.linkedCase.status").value("AWAITING_TRANSFER"));

		timelineOf(caseId)
			.andExpect(jsonPath("$.content[*].type",
					contains("REPORTED", "ASSIGNED", "STATUS_CHANGED", "STATUS_CHANGED", "TRANSFER_LINKED",
							"TRANSFER_RECEIVED")))
			.andExpect(jsonPath("$.content[4].note").value(TR1 + ": Dell OptiPlex desktop. On its way from Polonnaruwa"
					+ " Rehabilitation Centre to Head Office since " + TODAY.minusDays(1)
					+ ", carried by S. Bandara (driver)."));

		// A second transfer under the same case moves it from where it stands.
		String second = requestFor(caseId);
		dispatch(second, TODAY).andExpect(jsonPath("$.linkedCase.status").value("DISPATCHED"));
		asOfficer(get(transfers()).param("caseId", caseId)).andExpect(jsonPath("$.content", hasSize(2)));
		transfersOf(this.staff.session(), caseId)
			.andExpect(jsonPath("$[*].transferNumber", contains(TR1, "TR-" + YEAR + "-0002")))
			.andExpect(jsonPath("$[*].status", contains("RECEIVED", "DISPATCHED")));
	}

	// --- leaving and arriving ---------------------------------------------------------------

	@Test
	void anItemLeavesBeforeItArrivesAndNeitherHappensInTheFuture() throws Exception {
		String transferId = request("Laser printer");
		String url = transfers() + "/" + transferId;

		asOfficer(put(url + "/dispatch").content("{}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		dispatch(this.officer.session(), transferId, TODAY, "   ", null).andExpect(status().isBadRequest());
		dispatch(this.officer.session(), transferId, TODAY, "x".repeat(201), null).andExpect(status().isBadRequest());
		asOfficer(put(url + "/dispatch").content("{\"dispatchedOn\": \"yesterday\", \"handedOverBy\": \"K. Perera\"}"))
			.andExpect(status().isBadRequest());
		dispatch(transferId, TODAY.plusDays(1)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("transfer.date-in-future"));
		// It cannot arrive before anyone recorded that it left.
		receive(transferId, TODAY).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.not-dispatched"));
		asOfficer(get(url)).andExpect(jsonPath("$.status").value("REQUESTED"))
			.andExpect(jsonPath("$.version").value(0));

		// Who carries it is optional.
		dispatch(this.officer.session(), transferId, TODAY.minusDays(2), "K. Perera", null).andExpect(status().isOk())
			.andExpect(jsonPath("$.dispatch.carriedBy").doesNotExist())
			.andExpect(jsonPath("$.whereabouts.heldBy").doesNotExist())
			.andExpect(jsonPath("$.whereabouts.summary").value("On its way from Polonnaruwa Rehabilitation Centre to"
					+ " Head Office since " + TODAY.minusDays(2) + "."));

		asOfficer(put(url + "/receipt").content("{}")).andExpect(status().isBadRequest());
		receive(this.officer.session(), transferId, TODAY, "  ").andExpect(status().isBadRequest());
		receive(transferId, TODAY.plusDays(1)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("transfer.date-in-future"));
		receive(transferId, TODAY.minusDays(3)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.received-before-dispatched"));
		asOfficer(get(url)).andExpect(jsonPath("$.status").value("DISPATCHED"))
			.andExpect(jsonPath("$.version").value(1));
		historyOf(transferId).andExpect(jsonPath("$.content[*].type", contains("REQUESTED", "DISPATCHED")))
			.andExpect(jsonPath("$.content[1].note")
				.value("Dispatched on " + TODAY.minusDays(2) + ", handed over by K. Perera"));

		// The same day it left is fine.
		receive(transferId, TODAY.minusDays(2)).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RECEIVED"));
		asOfficer(get(transfers()).param("status", "RECEIVED")).andExpect(jsonPath("$.content", hasSize(1)));
		asOfficer(get(transfers()).param("status", "DISPATCHED")).andExpect(jsonPath("$.content", hasSize(0)));
	}

	@Test
	void whatWasRecordedCanBeCorrectedAndTheCorrectionIsOnRecord() throws Exception {
		String caseId = reportCase("Desktop computer will not start");
		String transferId = requestFor(caseId);
		String url = transfers() + "/" + transferId;
		dispatch(transferId, TODAY.minusDays(3)).andExpect(status().isOk());

		// Sending the same again changes nothing and records nothing.
		dispatch(transferId, TODAY.minusDays(3)).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
		// It actually left a day later, and the administrator handed it over.
		dispatch(this.a.administrator().session(), transferId, TODAY.minusDays(2), "The administrator", null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DISPATCHED"))
			.andExpect(jsonPath("$.dispatch.dispatchedOn").value(TODAY.minusDays(2).toString()))
			.andExpect(jsonPath("$.dispatch.handedOverBy").value("The administrator"))
			.andExpect(jsonPath("$.dispatch.carriedBy").doesNotExist())
			.andExpect(jsonPath("$.version").value(2));

		receive(transferId, TODAY.minusDays(1)).andExpect(status().isOk());
		receive(transferId, TODAY.minusDays(1)).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(3));
		receive(this.officer.session(), transferId, TODAY, "M. Fernando").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RECEIVED"))
			.andExpect(jsonPath("$.receipt.receivedBy").value("M. Fernando"))
			.andExpect(jsonPath("$.whereabouts.heldBy").value("M. Fernando"))
			.andExpect(jsonPath("$.version").value(4));
		// The day it left is corrected once more. After that, a correction of the day it arrived
		// cannot put that before the day it left.
		dispatch(transferId, TODAY).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(5));
		receive(transferId, TODAY.minusDays(1)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.received-before-dispatched"));

		// The item has left, so its route is a fact. What it is can still be put right.
		String corrected = """
				{"itemDescription": "%s", "itemIdentifier": "BOR/INV/2021/0456",
				 "reason": "For inspection at Head Office.", "from": {"locationId": "%s"}, "to": %s, "version": 5}
				""";
		asOfficer(put(url).content(corrected.formatted("Dell OptiPlex desktop", this.polonnaruwa,
				"{\"place\": \"ABC Computers, Colombo 03\"}")))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.route-fixed"));
		asOfficer(put(url).content(corrected.formatted("Dell OptiPlex 3080 desktop", this.polonnaruwa,
				"{\"locationId\": \"" + this.headOffice + "\"}")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.itemDescription").value("Dell OptiPlex 3080 desktop"))
			.andExpect(jsonPath("$.status").value("RECEIVED"));

		historyOf(transferId)
			.andExpect(jsonPath("$.content[*].type",
					contains("REQUESTED", "CASE_LINKED", "DISPATCHED", "DETAILS_CHANGED", "RECEIVED", "DETAILS_CHANGED",
							"DETAILS_CHANGED", "DETAILS_CHANGED")))
			.andExpect(jsonPath("$.content[3].note").value("Dispatch corrected. Dispatched on: " + TODAY.minusDays(3)
					+ " → " + TODAY.minusDays(2)
					+ "; Handed over by: K. Perera → The administrator; Carried by: S. Bandara (driver) → (none)"))
			.andExpect(jsonPath("$.content[3].actor.displayName").value("Invited Person"))
			.andExpect(jsonPath("$.content[5].note").value("Receipt corrected. Received on: " + TODAY.minusDays(1)
					+ " → " + TODAY + "; Received by: N. Silva → M. Fernando"))
			.andExpect(jsonPath("$.content[7].note")
				.value("Item: Dell OptiPlex desktop → Dell OptiPlex 3080 desktop"));
		// The case was told the old facts. Those entries stay, and later ones correct them.
		timelineOf(caseId)
			.andExpect(jsonPath("$.content[*].type",
					contains("REPORTED", "TRANSFER_LINKED", "TRANSFER_DISPATCHED", "TRANSFER_CORRECTED",
							"TRANSFER_RECEIVED", "TRANSFER_CORRECTED", "TRANSFER_CORRECTED")))
			.andExpect(jsonPath("$.content[3].note").value(COMPUTER + ". Dispatch corrected. Dispatched on: "
					+ TODAY.minusDays(3) + " → " + TODAY.minusDays(2)
					+ "; Handed over by: K. Perera → The administrator; Carried by: S. Bandara (driver) → (none)."))
			.andExpect(jsonPath("$.content[5].note").value(COMPUTER + ". Receipt corrected. Received on: "
					+ TODAY.minusDays(1) + " → " + TODAY + "; Received by: N. Silva → M. Fernando."));
		transfersOf(this.staff.session(), caseId).andExpect(jsonPath("$[0].receivedOn").value(TODAY.toString()))
			.andExpect(jsonPath("$[0].itemDescription").value("Dell OptiPlex 3080 desktop"));
	}

	// --- cancelling and withdrawing ---------------------------------------------------------

	@Test
	void aTransferIsCancelledWithAReasonOnlyBeforeTheItemLeaves() throws Exception {
		String caseId = reportCase("Desktop computer will not start");
		moveCase(caseId, "LETTER_PREPARED", "AWAITING_TRANSFER");
		String transferId = requestFor(caseId);
		String url = transfers() + "/" + transferId;

		cancel(transferId, "   ").andExpect(status().isBadRequest());
		cancel(transferId, "x".repeat(501)).andExpect(status().isBadRequest());
		cancel(transferId, "  A technician will repair it at the centre instead  ").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CANCELLED"))
			.andExpect(jsonPath("$.closedReason").value("A technician will repair it at the centre instead"))
			.andExpect(jsonPath("$.transferNumber").value(TR1))
			.andExpect(jsonPath("$.dispatch").doesNotExist())
			// The item never went anywhere.
			.andExpect(jsonPath("$.whereabouts.state").value("AT_ORIGIN"))
			.andExpect(jsonPath("$.whereabouts.summary")
				.value("At Polonnaruwa Rehabilitation Centre. The transfer to Head Office was cancelled."));

		// Nothing more can be done to it.
		for (ResultActions attempt : new ResultActions[] { cancel(transferId, "Again"), withdraw(transferId, "Again"),
				dispatch(transferId, TODAY), receive(transferId, TODAY),
				link(transferId, reportCase("Another case")), unlink(this.officer.session(), transferId),
				asOfficer(put(url).content(toHeadOffice(item("Changed") + ", \"version\": 1"))) }) {
			attempt.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("transfer.cancelled"));
		}

		// It is still on record, and its number is not reused.
		asOfficer(get(transfers()).param("status", "CANCELLED")).andExpect(jsonPath("$.content", hasSize(1)));
		historyOf(transferId).andExpect(jsonPath("$.content[*].type", contains("REQUESTED", "CASE_LINKED", "CANCELLED")))
			.andExpect(jsonPath("$.content[2].note").value("A technician will repair it at the centre instead"));
		asOfficer(post(transfers()).content(toHeadOffice(item("Another computer"))))
			.andExpect(jsonPath("$.transferNumber").value("TR-" + YEAR + "-0002"));
		// The case is told, and stays where it was.
		timelineOf(caseId)
			.andExpect(jsonPath("$.content[*].type",
					contains("REPORTED", "ASSIGNED", "STATUS_CHANGED", "STATUS_CHANGED", "TRANSFER_LINKED",
							"TRANSFER_CANCELLED")))
			.andExpect(jsonPath("$.content[5].note").value(COMPUTER
					+ ". Cancelled before the item left: A technician will repair it at the centre instead"));
		caseOf(caseId).andExpect(jsonPath("$.status").value("AWAITING_TRANSFER"));
		transfersOf(this.staff.session(), caseId).andExpect(jsonPath("$[*].status", contains("CANCELLED")));

		// Once an item has left, its transfer has to be followed to the end.
		String gone = request("Laser printer");
		dispatch(gone, TODAY).andExpect(status().isOk());
		cancel(gone, "Changed our minds").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.already-dispatched"));
		receive(gone, TODAY).andExpect(status().isOk());
		cancel(gone, "Changed our minds").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.already-dispatched"));
	}

	@Test
	void aTransferEnteredByMistakeIsWithdrawnAtAnyStageAndThenLeftAlone() throws Exception {
		String caseId = reportCase("Desktop computer will not start");
		moveCase(caseId, "LETTER_PREPARED", "AWAITING_TRANSFER");
		String transferId = requestFor(caseId);
		String url = transfers() + "/" + transferId;
		dispatch(transferId, TODAY.minusDays(1)).andExpect(status().isOk());

		withdraw(transferId, "   ").andExpect(status().isBadRequest());
		withdraw(transferId, "  It was the other computer that was sent  ").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("WITHDRAWN"))
			.andExpect(jsonPath("$.closedReason").value("It was the other computer that was sent"))
			// What it said is kept, but it no longer says where anything is.
			.andExpect(jsonPath("$.dispatch.handedOverBy").value("K. Perera"))
			.andExpect(jsonPath("$.whereabouts").doesNotExist())
			.andExpect(jsonPath("$.linkedCase.id").value(caseId));

		for (ResultActions attempt : new ResultActions[] { withdraw(transferId, "Again"), cancel(transferId, "Again"),
				dispatch(transferId, TODAY), receive(transferId, TODAY),
				link(transferId, reportCase("Another case")), unlink(this.officer.session(), transferId),
				asOfficer(put(url).content(toHeadOffice(item("Changed") + ", \"version\": 2"))) }) {
			attempt.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("transfer.withdrawn"));
		}

		asOfficer(get(transfers()).param("status", "WITHDRAWN")).andExpect(jsonPath("$.content", hasSize(1)));
		historyOf(transferId)
			.andExpect(jsonPath("$.content[*].type", contains("REQUESTED", "CASE_LINKED", "DISPATCHED", "WITHDRAWN")))
			.andExpect(jsonPath("$.content[3].note").value("It was the other computer that was sent"));
		// The case is told, and shows the transfer as withdrawn rather than hiding it. A case
		// never moves backwards, so it stays at the stage the mistaken dispatch took it to.
		timelineOf(caseId)
			.andExpect(jsonPath("$.content[*].type",
					contains("REPORTED", "ASSIGNED", "STATUS_CHANGED", "STATUS_CHANGED", "TRANSFER_LINKED",
							"TRANSFER_DISPATCHED", "STATUS_CHANGED", "TRANSFER_WITHDRAWN")))
			.andExpect(jsonPath("$.content[7].note")
				.value(COMPUTER + ". Entered by mistake: It was the other computer that was sent"));
		caseOf(caseId).andExpect(jsonPath("$.status").value("DISPATCHED"));
		transfersOf(this.staff.session(), caseId).andExpect(jsonPath("$[*].status", contains("WITHDRAWN")))
			.andExpect(jsonPath("$[0].whereabouts").doesNotExist());

		// A transfer that has arrived, or has not even left, can be withdrawn too.
		String arrived = request("Laser printer");
		dispatch(arrived, TODAY).andExpect(status().isOk());
		receive(arrived, TODAY).andExpect(status().isOk());
		withdraw(arrived, "Entered twice").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("WITHDRAWN"))
			.andExpect(jsonPath("$.receipt.receivedBy").value("N. Silva"));
		withdraw(request("Monitor"), "Entered twice").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("WITHDRAWN"))
			.andExpect(jsonPath("$.dispatch").doesNotExist());
	}

	// --- belonging to a case ----------------------------------------------------------------

	@Test
	void aTransferBelongsToOneCaseAtMostAndTheLinkCanBeTakenOff() throws Exception {
		String caseId = reportCase("Desktop computer will not start");
		String other = reportCase("Printer jams");
		String transferId = request("Dell OptiPlex desktop");
		String described = TR1 + ": Dell OptiPlex desktop";

		link(transferId, UUID.randomUUID().toString()).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		unlink(this.officer.session(), transferId).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("transfer.case-not-linked"));

		link(transferId, caseId).andExpect(status().isOk())
			.andExpect(jsonPath("$.linkedCase.id").value(caseId))
			.andExpect(jsonPath("$.version").value(1));
		// Linking it again changes nothing and records nothing.
		link(this.a.administrator().session(), transferId, caseId).andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(1));
		link(transferId, other).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.already-linked"));
		asOfficer(get(transfers()).param("caseId", caseId)).andExpect(jsonPath("$.content", hasSize(1)));
		asOfficer(get(transfers()).param("caseId", other)).andExpect(jsonPath("$.content", hasSize(0)));
		transfersOf(this.staff.session(), other).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));

		unlink(this.officer.session(), transferId).andExpect(status().isOk())
			.andExpect(jsonPath("$.linkedCase").doesNotExist())
			.andExpect(jsonPath("$.version").value(2));
		transfersOf(this.staff.session(), caseId).andExpect(jsonPath("$", hasSize(0)));
		// Now it can be filed under the other case.
		link(transferId, other).andExpect(status().isOk()).andExpect(jsonPath("$.linkedCase.id").value(other));

		historyOf(transferId)
			.andExpect(
					jsonPath("$.content[*].type", contains("REQUESTED", "CASE_LINKED", "CASE_UNLINKED", "CASE_LINKED")))
			.andExpect(jsonPath("$.content[2].note").value("IT-" + YEAR + "-0001: Desktop computer will not start"))
			.andExpect(jsonPath("$.content[3].note").value("IT-" + YEAR + "-0002: Printer jams"));
		timelineOf(caseId)
			.andExpect(jsonPath("$.content[*].type", contains("REPORTED", "TRANSFER_LINKED", "TRANSFER_UNLINKED")))
			.andExpect(jsonPath("$.content[2].note").value(described + "."));
		timelineOf(other).andExpect(jsonPath("$.content[*].type", contains("REPORTED", "TRANSFER_LINKED")));
	}

	@Test
	void theItemComesFromTheCaseOnlyWhenTheTransferDoesNotNameIt() throws Exception {
		String caseId = reportCase("Desktop computer will not start");
		String bare = id(as(this.staff.session(), post(cases()).content("""
				{"type": "SERVICE_REQUEST", "category": "NETWORK", "title": "No internet", "description": "Since Monday."}
				""")));

		// Named by the transfer: taken as written, and the case's serial number is not assumed.
		asOfficer(post(transfers()).content(toHeadOffice(item("Its monitor") + ", \"caseId\": \"" + caseId + "\"")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.itemDescription").value("Its monitor"))
			.andExpect(jsonPath("$.itemIdentifier").doesNotExist())
			.andExpect(jsonPath("$.linkedCase.id").value(caseId));
		// Not named, but with a serial number of its own.
		asOfficer(post(transfers())
			.content(toHeadOffice("\"itemIdentifier\": \"SN-777\", \"caseId\": \"" + caseId + "\"")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.itemDescription").value("Dell OptiPlex desktop"))
			.andExpect(jsonPath("$.itemIdentifier").value("SN-777"));

		// Nothing to go by.
		asOfficer(post(transfers()).content(toHeadOffice(null))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("transfer.item-required"));
		asOfficer(post(transfers()).content(toHeadOffice("\"caseId\": \"" + bare + "\"")))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("transfer.item-required"));
		asOfficer(post(transfers()).content(toHeadOffice("\"caseId\": \"" + UUID.randomUUID() + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		asOfficer(post(transfers()).content(toHeadOffice("\"caseId\": \"not-an-id\"")))
			.andExpect(status().isBadRequest());

		// The attempts recorded nothing and used up no transfer number.
		asOfficer(get(transfers())).andExpect(jsonPath("$.content", hasSize(2)));
		asOfficer(post(transfers()).content(toHeadOffice(item("A third") + ", \"caseId\": \"" + bare + "\"")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.transferNumber").value("TR-" + YEAR + "-0003"));
		timelineOf(bare).andExpect(jsonPath("$.content[*].type", contains("REPORTED", "TRANSFER_LINKED")));
	}

	// --- who may do what --------------------------------------------------------------------

	@Test
	void onlyItStaffRecordWhatHappensAndOnlyThoseWhoSeeACaseSeeItsTransfers() throws Exception {
		String caseId = reportCase("Desktop computer will not start");
		String transferId = requestFor(caseId);
		JoinedMember colleague = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember manager = TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER");

		for (MockHttpSession session : new MockHttpSession[] { this.staff.session(), manager.session() }) {
			dispatch(session, transferId, TODAY, "K. Perera", null).andExpect(status().isForbidden());
			receive(session, transferId, TODAY, "N. Silva").andExpect(status().isForbidden());
			close(session, transferId, "cancel", "No").andExpect(status().isForbidden());
			close(session, transferId, "withdraw", "No").andExpect(status().isForbidden());
			link(session, transferId, caseId).andExpect(status().isForbidden());
			unlink(session, transferId).andExpect(status().isForbidden());
			as(session, get(transfers()).param("caseId", caseId)).andExpect(status().isForbidden());
		}
		asOfficer(get(transfers() + "/" + transferId)).andExpect(jsonPath("$.status").value("REQUESTED"))
			.andExpect(jsonPath("$.version").value(0));

		// The reporter sees the transfers of their case. Someone who cannot see the case is
		// told there is no such case, exactly as for one that does not exist.
		transfersOf(this.staff.session(), caseId).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)));
		transfersOf(this.a.administrator().session(), caseId).andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)));
		for (MockHttpSession session : new MockHttpSession[] { colleague.session(), manager.session() }) {
			transfersOf(session, caseId).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("case.not-found"));
		}
		transfersOf(this.staff.session(), UUID.randomUUID().toString()).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		this.mockMvc.perform(get(cases() + "/" + caseId + "/transfers")).andExpect(status().isUnauthorized());
	}

	@Test
	void anotherInstitutionsTransfersAndCasesAreOutOfReach() throws Exception {
		Institution b = TestInstitutions.createActive(this.mockMvc);
		MockHttpSession adminOfB = b.administrator().session();
		String caseOfA = reportCase("Desktop computer will not start");
		String transferOfA = requestFor(caseOfA);
		String caseOfB = reportCase(b, adminOfB, "A case of the other institution");
		String transfersOfB = base(b) + "/transfers";

		// Through its own address, the other institution finds none of this.
		as(adminOfB, put(transfersOfB + "/" + transferOfA + "/dispatch")
			.content("{\"dispatchedOn\": \"%s\", \"handedOverBy\": \"Someone\"}".formatted(TODAY)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("transfer.not-found"));
		as(adminOfB, put(transfersOfB + "/" + transferOfA + "/receipt")
			.content("{\"receivedOn\": \"%s\", \"receivedBy\": \"Someone\"}".formatted(TODAY)))
			.andExpect(status().isNotFound());
		as(adminOfB, post(transfersOfB + "/" + transferOfA + "/withdraw").content("{\"reason\": \"Mine now\"}"))
			.andExpect(status().isNotFound());
		as(adminOfB, post(transfersOfB + "/" + transferOfA + "/cancel").content("{\"reason\": \"Mine now\"}"))
			.andExpect(status().isNotFound());
		as(adminOfB, put(transfersOfB + "/" + transferOfA + "/case/" + caseOfB)).andExpect(status().isNotFound());
		as(adminOfB, delete(transfersOfB + "/" + transferOfA + "/case")).andExpect(status().isNotFound());
		as(adminOfB, get(base(b) + "/cases/" + caseOfA + "/transfers")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		as(adminOfB, get(transfersOfB).param("caseId", caseOfA)).andExpect(jsonPath("$.content", hasSize(0)));
		// Through the first institution's address, its administrator is nobody there.
		as(adminOfB, get(cases() + "/" + caseOfA + "/transfers")).andExpect(status().isNotFound());
		as(adminOfB, put(transfers() + "/" + transferOfA + "/case/" + caseOfB)).andExpect(status().isNotFound());

		// A transfer cannot be filed under another institution's case, or be asked for under one.
		link(transferOfA, caseOfB).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		asOfficer(post(transfers()).content(toHeadOffice(item("Monitor") + ", \"caseId\": \"" + caseOfB + "\"")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));

		asOfficer(get(transfers() + "/" + transferOfA)).andExpect(jsonPath("$.status").value("REQUESTED"))
			.andExpect(jsonPath("$.linkedCase.id").value(caseOfA))
			.andExpect(jsonPath("$.version").value(0));
		// Even plain SQL inside the first institution cannot point a transfer at the other's case.
		refused("UPDATE equipment_transfer SET case_id = ? WHERE id = ?", "fk_equipment_transfer_case",
				UUID.fromString(caseOfB), UUID.fromString(transferOfA));
	}

	// --- the database -----------------------------------------------------------------------

	/** The rules about leaving, arriving and being called off hold even for SQL that skips the application. */
	@Test
	void theDatabaseHoldsTheRulesAboutLeavingAndArrivingItself() throws Exception {
		UUID asked = UUID.fromString(request("A computer"));
		String onItsWay = request("A printer");
		dispatch(onItsWay, TODAY.minusDays(2)).andExpect(status().isOk());
		UUID gone = UUID.fromString(onItsWay);

		// Left without a day or a name, or said to have left while still only asked for.
		refused("UPDATE equipment_transfer SET status = 'DISPATCHED' WHERE id = ?", "ck_equipment_transfer_dispatch",
				asked);
		refused("UPDATE equipment_transfer SET dispatched_on = current_date, handed_over_by = 'X' WHERE id = ?",
				"ck_equipment_transfer_dispatch", asked);
		refused("UPDATE equipment_transfer SET handed_over_by = NULL WHERE id = ?", "ck_equipment_transfer_dispatch",
				gone);
		refused("UPDATE equipment_transfer SET handed_over_by = ' X ' WHERE id = ?", "ck_equipment_transfer_dispatch",
				gone);
		refused("UPDATE equipment_transfer SET carried_by = 'A driver' WHERE id = ?", "ck_equipment_transfer_dispatch",
				asked);
		// Arrived without a day or a name, without having left, or before it left.
		refused("UPDATE equipment_transfer SET status = 'RECEIVED' WHERE id = ?", "ck_equipment_transfer_receipt",
				gone);
		refused("UPDATE equipment_transfer SET received_on = current_date, received_by = 'X' WHERE id = ?",
				"ck_equipment_transfer_receipt", gone);
		refused("""
				UPDATE equipment_transfer SET status = 'RECEIVED', received_on = dispatched_on - 1, received_by = 'X'
				 WHERE id = ?
				""", "ck_equipment_transfer_receipt", gone);
		refused("""
				UPDATE equipment_transfer SET status = 'RECEIVED', received_on = current_date WHERE id = ?
				""", "ck_equipment_transfer_receipt", gone);
		// Called off without a reason, or given a reason without being called off.
		refused("UPDATE equipment_transfer SET status = 'CANCELLED' WHERE id = ?",
				"ck_equipment_transfer_closed_reason", asked);
		refused("UPDATE equipment_transfer SET status = 'WITHDRAWN', closed_reason = '  ' WHERE id = ?",
				"ck_equipment_transfer_closed_reason", gone);
		refused("UPDATE equipment_transfer SET closed_reason = 'No reason to have one' WHERE id = ?",
				"ck_equipment_transfer_closed_reason", asked);
		// Cancelled after it left.
		refused("UPDATE equipment_transfer SET status = 'CANCELLED', closed_reason = 'Too late' WHERE id = ?",
				"ck_equipment_transfer_dispatch", gone);
		// A case that does not exist.
		refused("UPDATE equipment_transfer SET case_id = ? WHERE id = ?", "fk_equipment_transfer_case",
				UUID.randomUUID(), asked);
		// Kinds of entry nobody knows.
		refused("""
				INSERT INTO equipment_transfer_activity (id, institution_id, transfer_id, activity_type, actor, occurred_at)
				SELECT gen_random_uuid(), institution_id, id, 'TELEPORTED', requested_by, now()
				  FROM equipment_transfer WHERE id = ?
				""", "ck_equipment_transfer_activity_type", asked);
	}

	private void refused(String sql, String constraint, Object... arguments) {
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update(sql, arguments)))
			.as(sql)
			.rootCause()
			.hasMessageContaining(constraint);
	}

}
