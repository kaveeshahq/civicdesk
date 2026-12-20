package com.civicdesk.transfer;

import java.time.LocalDate;
import java.time.ZoneId;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sending an item back, end to end: the return as a transfer of its own, who the item is handed
 * back to, where the item is said to be along the way, and the case that is marked Returned
 * when its equipment is home again.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class TransferReturnIT {

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Colombo"));

	private static final int YEAR = TODAY.getYear();

	private static final String TR1 = "TR-" + YEAR + "-0001";

	private static final String TR2 = "TR-" + YEAR + "-0002";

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

	private ResultActions sendBack(MockHttpSession session, String transferId, String reason) throws Exception {
		return as(session,
				post(transfers() + "/" + transferId + "/return").content("{\"reason\": \"%s\"}".formatted(reason)));
	}

	private ResultActions sendBack(String transferId) throws Exception {
		return sendBack(this.officer.session(), transferId, "Repaired; to go back to the centre.");
	}

	private ResultActions handBack(String transferId, LocalDate on, String handedBackTo) throws Exception {
		return asOfficer(put(transfers() + "/" + transferId + "/receipt").content("""
				{"receivedOn": "%s", "receivedBy": "N. Silva", "handedBackTo": "%s"}
				""".formatted(on, handedBackTo)));
	}

	private ResultActions transfer(String transferId) throws Exception {
		return asOfficer(get(transfers() + "/" + transferId));
	}

	/** A transfer that left five days ago and arrived four days ago. */
	private String arrived(String transferId) throws Exception {
		dispatch(transferId, TODAY.minusDays(5)).andExpect(status().isOk());
		receive(transferId, TODAY.minusDays(4)).andExpect(status().isOk());
		return transferId;
	}

	// --- the computer comes home -------------------------------------------------------------

	@Test
	void theRepairedComputerIsSentBackHandedToItsUserAndTheCaseIsMarkedReturned() throws Exception {
		String caseId = reportCase("Desktop computer will not start");
		moveCase(caseId, "LETTER_PREPARED", "AWAITING_TRANSFER");
		String out = arrived(requestFor(caseId));
		moveCase(caseId, "UNDER_INSPECTION", "REPAIRING");
		String polonnaruwaName = "Polonnaruwa Rehabilitation Centre";
		String back = TR2 + ": Dell OptiPlex desktop (BOR/INV/2021/0456)";

		// Head Office asks for the repaired computer to go back.
		MvcResult asked = sendBack(out).andExpect(status().isCreated())
			.andExpect(jsonPath("$.transferNumber").value(TR2))
			.andExpect(jsonPath("$.status").value("REQUESTED"))
			.andExpect(jsonPath("$.itemDescription").value("Dell OptiPlex desktop"))
			.andExpect(jsonPath("$.itemIdentifier").value("BOR/INV/2021/0456"))
			.andExpect(jsonPath("$.reason").value("Repaired; to go back to the centre."))
			.andExpect(jsonPath("$.from.name").value("Head Office"))
			.andExpect(jsonPath("$.to.name").value(polonnaruwaName))
			.andExpect(jsonPath("$.returnOf.id").value(out))
			.andExpect(jsonPath("$.returnOf.transferNumber").value(TR1))
			.andExpect(jsonPath("$.returnOf.status").value("RECEIVED"))
			.andExpect(jsonPath("$.returnTransfer").doesNotExist())
			.andExpect(jsonPath("$.linkedCase.id").value(caseId))
			.andExpect(jsonPath("$.whereabouts.state").value("AT_ORIGIN"))
			.andExpect(jsonPath("$.whereabouts.place.name").value("Head Office"))
			.andReturn();
		String home = JsonPath.read(asked.getResponse().getContentAsString(), "$.id");
		assertThat(asked.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(transfers() + "/" + home);
		// The transfer that brought it names its return, and still says the computer is at Head Office.
		transfer(out).andExpect(jsonPath("$.returnTransfer.id").value(home))
			.andExpect(jsonPath("$.returnTransfer.transferNumber").value(TR2))
			.andExpect(jsonPath("$.returnTransfer.status").value("REQUESTED"))
			.andExpect(jsonPath("$.returnOf").doesNotExist())
			.andExpect(jsonPath("$.whereabouts.state").value("AT_DESTINATION"))
			.andExpect(jsonPath("$.status").value("RECEIVED"));

		// It leaves Head Office. The case waits: the computer is not back yet.
		dispatch(home, TODAY.minusDays(2)).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DISPATCHED"))
			.andExpect(jsonPath("$.linkedCase.status").value("REPAIRING"));
		String onItsWay = "On its way from Head Office to " + polonnaruwaName + " since " + TODAY.minusDays(2)
				+ ", carried by S. Bandara (driver).";
		transfer(home).andExpect(jsonPath("$.whereabouts.state").value("IN_TRANSIT"))
			.andExpect(jsonPath("$.whereabouts.summary").value(onItsWay));
		transfer(out).andExpect(jsonPath("$.whereabouts.state").value("RETURNING"))
			.andExpect(jsonPath("$.whereabouts.place").doesNotExist())
			.andExpect(jsonPath("$.whereabouts.heldBy").value("S. Bandara (driver)"))
			.andExpect(jsonPath("$.whereabouts.since").value(TODAY.minusDays(2).toString()))
			.andExpect(jsonPath("$.whereabouts.summary").value("Sent back with " + TR2 + ". " + onItsWay));

		// It arrives at the centre and is handed back to the officer who uses it.
		String isHome = "At " + polonnaruwaName + " since " + TODAY.minusDays(1)
				+ ", received by N. Silva, handed back to S. Fernando.";
		handBack(home, TODAY.minusDays(1), "  S. Fernando ").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RECEIVED"))
			.andExpect(jsonPath("$.receipt.receivedBy").value("N. Silva"))
			.andExpect(jsonPath("$.receipt.handedBackTo").value("S. Fernando"))
			.andExpect(jsonPath("$.whereabouts.state").value("AT_DESTINATION"))
			.andExpect(jsonPath("$.whereabouts.place.name").value(polonnaruwaName))
			.andExpect(jsonPath("$.whereabouts.heldBy").value("S. Fernando"))
			.andExpect(jsonPath("$.whereabouts.summary").value(isHome))
			// The case was waiting for exactly this.
			.andExpect(jsonPath("$.linkedCase.status").value("RETURNED"));
		transfer(out).andExpect(jsonPath("$.whereabouts.state").value("RETURNED"))
			.andExpect(jsonPath("$.whereabouts.place.name").value(polonnaruwaName))
			.andExpect(jsonPath("$.whereabouts.heldBy").value("S. Fernando"))
			.andExpect(jsonPath("$.whereabouts.since").value(TODAY.minusDays(1).toString()))
			.andExpect(jsonPath("$.whereabouts.summary").value("Sent back with " + TR2 + ". " + isHome))
			.andExpect(jsonPath("$.returnTransfer.status").value("RECEIVED"));

		// The case's timeline tells the way back in its own words.
		String arrivedBack = back + ". Arrived back on " + TODAY.minusDays(1) + " at " + polonnaruwaName
				+ ", received by N. Silva, handed back to S. Fernando.";
		timelineOf(caseId)
			.andExpect(jsonPath("$.content[*].type",
					contains("REPORTED", "ASSIGNED", "STATUS_CHANGED", "STATUS_CHANGED", "TRANSFER_LINKED",
							"TRANSFER_DISPATCHED", "STATUS_CHANGED", "TRANSFER_RECEIVED", "STATUS_CHANGED",
							"STATUS_CHANGED", "STATUS_CHANGED", "TRANSFER_LINKED", "TRANSFER_DISPATCHED",
							"TRANSFER_RECEIVED", "STATUS_CHANGED")))
			.andExpect(jsonPath("$.content[11].note").value(back + ". Return of " + TR1
					+ ". At Head Office. Not yet dispatched to " + polonnaruwaName + "."))
			.andExpect(jsonPath("$.content[12].note").value(back + ". Sent back on " + TODAY.minusDays(2)
					+ " from Head Office to " + polonnaruwaName
					+ ", handed over by K. Perera, carried by S. Bandara (driver)."))
			.andExpect(jsonPath("$.content[13].note").value(arrivedBack))
			.andExpect(jsonPath("$.content[14].fromStatus").value("REPAIRING"))
			.andExpect(jsonPath("$.content[14].toStatus").value("RETURNED"))
			.andExpect(jsonPath("$.content[14].note").value("Followed the transfer. " + arrivedBack));
		caseOf(caseId).andExpect(jsonPath("$.status").value("RETURNED"));
		// Each of the two transfers has the other in its history.
		historyOf(home)
			.andExpect(jsonPath("$.content[*].type", contains("REQUESTED", "CASE_LINKED", "DISPATCHED", "RECEIVED")))
			.andExpect(jsonPath("$.content[0].note").value("Return of " + TR1))
			.andExpect(jsonPath("$.content[3].note")
				.value("Received on " + TODAY.minusDays(1) + " by N. Silva, handed back to S. Fernando"));
		historyOf(out)
			.andExpect(jsonPath("$.content[*].type",
					contains("REQUESTED", "CASE_LINKED", "DISPATCHED", "RECEIVED", "RETURN_REQUESTED")))
			.andExpect(jsonPath("$.content[4].note").value(TR2));

		// The member of staff who reported the fault sees both journeys, and that the computer is back.
		transfersOf(this.staff.session(), caseId).andExpect(status().isOk())
			.andExpect(jsonPath("$[*].transferNumber", contains(TR1, TR2)))
			.andExpect(jsonPath("$[0].returnOf").doesNotExist())
			.andExpect(jsonPath("$[0].whereabouts.state").value("RETURNED"))
			.andExpect(jsonPath("$[1].returnOf.transferNumber").value(TR1))
			.andExpect(jsonPath("$[1].whereabouts.state").value("AT_DESTINATION"))
			.andExpect(jsonPath("$[1].whereabouts.heldBy").value("S. Fernando"));
		asOfficer(get(transfers()).param("caseId", caseId)).andExpect(jsonPath("$.content", hasSize(2)));
	}

	// --- what can be sent back ---------------------------------------------------------------

	@Test
	void onlyAnItemThatHasArrivedIsSentBackAndOnlyOnceAtATime() throws Exception {
		String out = request("Laser printer");

		sendBack(out).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("transfer.not-received"));
		dispatch(out, TODAY.minusDays(5)).andExpect(status().isOk());
		sendBack(out).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("transfer.not-received"));
		receive(out, TODAY.minusDays(4)).andExpect(status().isOk());
		sendBack(this.officer.session(), out, "   ").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		sendBack(this.officer.session(), UUID.randomUUID().toString(), "Repaired").andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("transfer.not-found"));

		// The attempts used up no transfer number.
		String back = id(sendBack(out).andExpect(jsonPath("$.transferNumber").value(TR2))
			.andExpect(jsonPath("$.linkedCase").doesNotExist()));
		sendBack(out).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.return-exists"))
			.andExpect(jsonPath("$.detail").value("This item is already being sent back with " + TR2 + "."));
		// A return is not itself sent back: sending the item out again is a new transfer.
		sendBack(back).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("transfer.is-return"));

		// While its return stands, the transfer it undoes cannot be withdrawn.
		withdraw(out, "Entered twice").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.has-return"));
		// A return that is called off no longer counts, so another can be asked for.
		cancel(back, "The printer stays for more tests").andExpect(status().isOk());
		transfer(out).andExpect(jsonPath("$.returnTransfer").doesNotExist())
			.andExpect(jsonPath("$.whereabouts.state").value("AT_DESTINATION"));
		String again = id(sendBack(out).andExpect(jsonPath("$.transferNumber").value("TR-" + YEAR + "-0003")));
		transfer(out).andExpect(jsonPath("$.returnTransfer.id").value(again));
		transfer(back).andExpect(jsonPath("$.status").value("CANCELLED"))
			.andExpect(jsonPath("$.returnOf.id").value(out));

		// With the return withdrawn too, the first transfer can be withdrawn, and then nothing goes back.
		withdraw(again, "Entered by mistake").andExpect(status().isOk());
		withdraw(out, "Entered by mistake").andExpect(status().isOk());
		sendBack(out).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("transfer.withdrawn"));
		historyOf(out)
			.andExpect(jsonPath("$.content[*].type",
					contains("REQUESTED", "DISPATCHED", "RECEIVED", "RETURN_REQUESTED", "RETURN_REQUESTED", "WITHDRAWN")))
			.andExpect(jsonPath("$.content[3].note").value(TR2))
			.andExpect(jsonPath("$.content[4].note").value("TR-" + YEAR + "-0003"));
	}

	@Test
	void aReturnGoesBackTheWayTheItemCameEvenToAnOutsidePlaceButNotToAClosedLocation() throws Exception {
		// To a repair shop and back.
		String toTheShop = arrived(id(asOfficer(post(transfers()).content("""
				{"itemDescription": "Laser printer", "accessories": "Power cable", "reason": "Fuser unit failed.",
				 "from": {"locationId": "%s"}, "to": {"place": "ABC Computers, Colombo 03"}}
				""".formatted(this.headOffice)))));
		String fromTheShop = id(asOfficer(post(transfers() + "/" + toTheShop + "/return")
			.content("{\"reason\": \"Repaired by the shop.\", \"accessories\": \"  Power cable and the old fuser unit \"}"))
			.andExpect(jsonPath("$.from.outside").value(true))
			.andExpect(jsonPath("$.from.name").value("ABC Computers, Colombo 03"))
			.andExpect(jsonPath("$.to.name").value("Head Office"))
			.andExpect(jsonPath("$.accessories").value("Power cable and the old fuser unit")));

		// Its route is not open to change, even before it has left. The rest is.
		String change = """
				{"itemDescription": "Laser printer", "accessories": %s, "reason": "Repaired by the shop.",
				 "from": {"place": "ABC Computers, Colombo 03"}, "to": {"locationId": "%s"}, "version": 0}
				""";
		asOfficer(put(transfers() + "/" + fromTheShop)
			.content(change.formatted("\"Power cable and the old fuser unit\"", this.polonnaruwa)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.route-fixed"));
		asOfficer(put(transfers() + "/" + fromTheShop).content(change.formatted("\"Power cable\"", this.headOffice)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accessories").value("Power cable"));

		// A centre that has closed since cannot be sent anything, not even its own equipment.
		String closing = location(this.a, "OLD", "A centre about to close");
		String fromClosing = arrived(id(asOfficer(post(transfers()).content("""
				{"itemDescription": "Monitor", "reason": "Inspection.", "from": {"locationId": "%s"},
				 "to": {"locationId": "%s"}}
				""".formatted(closing, this.headOffice)))));
		as(this.a.administrator().session(), post(base(this.a) + "/locations/" + closing + "/deactivate"))
			.andExpect(status().isOk());
		sendBack(fromClosing).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("location.inactive"));
		transfer(fromClosing).andExpect(jsonPath("$.returnTransfer").doesNotExist());
		historyOf(fromClosing).andExpect(jsonPath("$.content[*].type", contains("REQUESTED", "DISPATCHED", "RECEIVED")));
	}

	@Test
	void anItemIsNotSentBackBeforeItArrivedAndWhoGotItBackCanBeAddedLater() throws Exception {
		// Left five days ago, arrived four days ago.
		String out = arrived(request("Laser printer"));
		String back = id(sendBack(out));

		dispatch(back, TODAY.minusDays(5)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.return-before-arrival"));
		transfer(back).andExpect(jsonPath("$.status").value("REQUESTED"));
		// The day it arrived is fine.
		dispatch(back, TODAY.minusDays(4)).andExpect(status().isOk());
		// Neither journey can afterwards be corrected so that they overlap.
		dispatch(back, TODAY.minusDays(5)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.return-before-arrival"));
		receive(out, TODAY.minusDays(3)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.return-before-arrival"));
		receive(out, TODAY.minusDays(5)).andExpect(status().isOk());
		dispatch(back, TODAY.minusDays(5)).andExpect(status().isOk());

		// Only an item that has come back is handed back to someone.
		handBack(out, TODAY.minusDays(5), "S. Fernando").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("transfer.not-a-return"));
		asOfficer(put(transfers() + "/" + back + "/receipt").content("""
				{"receivedOn": "%s", "receivedBy": "N. Silva", "handedBackTo": "%s"}
				""".formatted(TODAY, "x".repeat(201)))).andExpect(status().isBadRequest());

		// Taken in at the centre first; the officer who uses it collects it later.
		receive(back, TODAY.minusDays(1)).andExpect(status().isOk())
			.andExpect(jsonPath("$.receipt.handedBackTo").doesNotExist())
			.andExpect(jsonPath("$.whereabouts.heldBy").value("N. Silva"))
			.andExpect(jsonPath("$.version").value(3));
		handBack(back, TODAY.minusDays(1), "S. Fernando").andExpect(status().isOk())
			.andExpect(jsonPath("$.receipt.handedBackTo").value("S. Fernando"))
			.andExpect(jsonPath("$.whereabouts.heldBy").value("S. Fernando"))
			.andExpect(jsonPath("$.version").value(4));
		handBack(back, TODAY.minusDays(1), "S. Fernando").andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(4));
		historyOf(back)
			.andExpect(jsonPath("$.content[*].type",
					contains("REQUESTED", "DISPATCHED", "DETAILS_CHANGED", "RECEIVED", "DETAILS_CHANGED")))
			.andExpect(jsonPath("$.content[3].note").value("Received on " + TODAY.minusDays(1) + " by N. Silva"))
			.andExpect(jsonPath("$.content[4].note")
				.value("Receipt corrected. Handed back to: (none) → S. Fernando"));
		transfer(out).andExpect(jsonPath("$.whereabouts.state").value("RETURNED"))
			.andExpect(jsonPath("$.whereabouts.heldBy").value("S. Fernando"));
	}

	// --- cases follow only when it is their next step -----------------------------------------

	@Test
	void aCaseIsMarkedReturnedOnlyWhenThatIsItsNextStep() throws Exception {
		// Nobody recorded the inspection: the case still says the computer has just been received.
		String notInspected = reportCase("Computer nobody recorded the inspection of");
		moveCase(notInspected, "LETTER_PREPARED", "AWAITING_TRANSFER");
		String first = id(sendBack(arrived(requestFor(notInspected))));
		// Waiting for a decision on the cost: that decision is not the driver's to make.
		String undecided = reportCase("Computer waiting for approval of the repair");
		moveCase(undecided, "LETTER_PREPARED", "AWAITING_TRANSFER");
		String second = id(sendBack(arrived(requestFor(undecided))));
		moveCase(undecided, "UNDER_INSPECTION", "AWAITING_APPROVAL");
		// Repaired on site as far as the case knows: by its stages the computer never left.
		String onSite = reportCase("Computer the case says never left");
		String third = id(sendBack(arrived(requestFor(onSite))));
		moveCase(onSite, "UNDER_INSPECTION");

		for (String back : new String[] { first, second, third }) {
			dispatch(back, TODAY.minusDays(2)).andExpect(status().isOk());
			handBack(back, TODAY.minusDays(1), "S. Fernando").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("RECEIVED"));
		}

		caseOf(notInspected).andExpect(jsonPath("$.status").value("RECEIVED"));
		caseOf(undecided).andExpect(jsonPath("$.status").value("AWAITING_APPROVAL"));
		caseOf(onSite).andExpect(jsonPath("$.status").value("UNDER_INSPECTION"));
		// Each was told all the same, and nothing was refused.
		timelineOf(onSite).andExpect(jsonPath("$.content[*].type",
				contains("REPORTED", "TRANSFER_LINKED", "TRANSFER_DISPATCHED", "TRANSFER_RECEIVED", "TRANSFER_LINKED",
						"ASSIGNED", "STATUS_CHANGED", "TRANSFER_DISPATCHED", "TRANSFER_RECEIVED")));
		// A return leaving never moves a case, whatever stage it is at.
		String waiting = reportCase("Computer still waiting to be collected");
		moveCase(waiting, "LETTER_PREPARED", "AWAITING_TRANSFER");
		String unrelated = arrived(request("Another computer"));
		String fourth = id(sendBack(unrelated));
		link(fourth, waiting).andExpect(status().isOk());
		dispatch(fourth, TODAY).andExpect(status().isOk())
			.andExpect(jsonPath("$.linkedCase.status").value("AWAITING_TRANSFER"));
	}

	// --- who may do what, and institutions kept apart -----------------------------------------

	@Test
	void onlyItStaffSendThingsBackAndAnotherInstitutionCannotReachAny() throws Exception {
		Institution b = TestInstitutions.createActive(this.mockMvc);
		MockHttpSession adminOfB = b.administrator().session();
		String caseId = reportCase("Desktop computer will not start");
		String out = arrived(requestFor(caseId));
		JoinedMember manager = TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER");

		sendBack(this.staff.session(), out, "I want it back").andExpect(status().isForbidden());
		sendBack(manager.session(), out, "I want it back").andExpect(status().isForbidden());
		this.mockMvc
			.perform(post(transfers() + "/" + out + "/return").with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\": \"Nobody\"}"))
			.andExpect(status().isUnauthorized());
		// Through its own address the other institution finds no such transfer; through this one it is nobody.
		as(adminOfB, post(base(b) + "/transfers/" + out + "/return").content("{\"reason\": \"Mine now\"}"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("transfer.not-found"));
		sendBack(adminOfB, out, "Mine now").andExpect(status().isNotFound());

		transfer(out).andExpect(jsonPath("$.returnTransfer").doesNotExist());
		asOfficer(get(transfers())).andExpect(jsonPath("$.content", hasSize(1)));
		sendBack(this.a.administrator().session(), out, "Repaired").andExpect(status().isCreated());
	}

	/** The rules about returns hold even for SQL that skips the application. */
	@Test
	void theDatabaseHoldsTheRulesAboutReturnsItself() throws Exception {
		Institution b = TestInstitutions.createActive(this.mockMvc);
		String here = location(b, "HO", "B's office");
		String there = location(b, "FLD", "B's field office");
		UUID transferOfB = UUID.fromString(id(as(b.administrator().session(), post(base(b) + "/transfers").content("""
				{"itemDescription": "B's printer", "reason": "Repair", "from": {"locationId": "%s"},
				 "to": {"locationId": "%s"}}
				""".formatted(here, there)))));
		UUID out = UUID.fromString(arrived(request("Laser printer")));
		UUID back = UUID.fromString(id(sendBack(out.toString())));
		UUID other = UUID.fromString(request("Monitor"));

		// An item is sent back once.
		refused("UPDATE equipment_transfer SET return_of = ? WHERE id = ?", "uq_equipment_transfer_open_return", out,
				other);
		// Not the return of itself, nor of another institution's transfer.
		refused("UPDATE equipment_transfer SET return_of = id WHERE id = ?", "ck_equipment_transfer_return_of", other);
		refused("UPDATE equipment_transfer SET return_of = ? WHERE id = ?", "fk_equipment_transfer_return_of",
				transferOfB, other);
		// Handed back only by a return, and only once it has arrived.
		refused("UPDATE equipment_transfer SET handed_back_to = 'S. Fernando' WHERE id = ?",
				"ck_equipment_transfer_handed_back", out);
		refused("UPDATE equipment_transfer SET handed_back_to = 'S. Fernando' WHERE id = ?",
				"ck_equipment_transfer_handed_back", back);
		// Kinds of entry nobody knows.
		refused("""
				INSERT INTO equipment_transfer_activity (id, institution_id, transfer_id, activity_type, actor, occurred_at)
				SELECT gen_random_uuid(), institution_id, id, 'RETURN_REGRETTED', requested_by, now()
				  FROM equipment_transfer WHERE id = ?
				""", "ck_equipment_transfer_activity_type", out);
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
