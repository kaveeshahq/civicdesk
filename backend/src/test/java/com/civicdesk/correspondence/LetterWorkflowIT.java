package com.civicdesk.correspondence;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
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
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sending and withdrawing letters, and linking them to cases, end to end. The first test is
 * the letter the project began with: Head Office asking the Polonnaruwa centre to send in a
 * broken computer.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class LetterWorkflowIT {

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Colombo"));

	private static final int YEAR = TODAY.getYear();

	/** The date on every outgoing letter these tests enter. */
	private static final LocalDate DATED = TODAY.minusDays(3);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private Institution a;

	private JoinedMember staff;

	private JoinedMember officer;

	@BeforeEach
	void anInstitutionWithStaffAndAnItOfficer() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
	}

	private static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	private String letters() {
		return base(this.a) + "/letters";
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

	private String id(ResultActions created) throws Exception {
		return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
				"$.id");
	}

	private static String outgoingBody(String reference, String subject) {
		return """
				{"direction": "OUTGOING", "referenceNumber": "%s", "subject": "%s", "letterDate": "%s",
				 "correspondent": "Officer in Charge, Polonnaruwa Rehabilitation Centre",
				 "summary": "Internal note for IT staff only."}
				""".formatted(reference, subject, DATED);
	}

	private String outgoing(Institution institution, MockHttpSession session, String reference, String subject)
			throws Exception {
		return id(as(session, post(base(institution) + "/letters").content(outgoingBody(reference, subject))));
	}

	private String outgoing(String reference, String subject) throws Exception {
		return outgoing(this.a, this.officer.session(), reference, subject);
	}

	private String incoming(String subject) throws Exception {
		return id(asOfficer(post(letters()).content("""
				{"direction": "INCOMING", "referenceNumber": "PRC/ADM/2026/45", "subject": "%s", "letterDate": "%s",
				 "correspondent": "Polonnaruwa Rehabilitation Centre", "receivedOn": "%s"}
				""".formatted(subject, TODAY.minusDays(6), TODAY.minusDays(4)))));
	}

	private String reportCase(Institution institution, MockHttpSession session, String title) throws Exception {
		return id(as(session, post(base(institution) + "/cases").content("""
				{"type": "EQUIPMENT_REPAIR", "category": "COMPUTER", "title": "%s", "description": "No power light."}
				""".formatted(title))));
	}

	private String reportCase(String title) throws Exception {
		return reportCase(this.a, this.staff.session(), title);
	}

	private ResultActions link(MockHttpSession session, String letterId, String caseId) throws Exception {
		return as(session, put(letters() + "/" + letterId + "/cases/" + caseId));
	}

	private ResultActions unlink(MockHttpSession session, String letterId, String caseId) throws Exception {
		return as(session, delete(letters() + "/" + letterId + "/cases/" + caseId));
	}

	private ResultActions dispatch(MockHttpSession session, String letterId, LocalDate sentOn, String method)
			throws Exception {
		return as(session, put(letters() + "/" + letterId + "/dispatch")
			.content("{\"sentOn\": \"%s\", \"deliveryMethod\": \"%s\"}".formatted(sentOn, method)));
	}

	private ResultActions withdraw(MockHttpSession session, String letterId, String reason) throws Exception {
		return as(session,
				post(letters() + "/" + letterId + "/withdraw").content("{\"reason\": \"%s\"}".formatted(reason)));
	}

	private ResultActions lettersOf(MockHttpSession session, String caseId) throws Exception {
		return as(session, get(cases() + "/" + caseId + "/letters"));
	}

	private ResultActions timelineOf(String caseId) throws Exception {
		return asOfficer(get(cases() + "/" + caseId + "/timeline"));
	}

	private ResultActions historyOf(String letterId) throws Exception {
		return asOfficer(get(letters() + "/" + letterId + "/history"));
	}

	// --- the Polonnaruwa letter -------------------------------------------------------------

	@Test
	void theLetterAskingForTheComputerIsFollowedFromBeingPreparedToBeingSent() throws Exception {
		String caseId = reportCase("Desktop computer will not start");
		String described = "OUT-" + YEAR + "-0001 (BOR/IT/2026/118): Send the computer to Head Office for inspection";

		// Head Office prepares the letter and files it under the case.
		String letterId = outgoing("BOR/IT/2026/118", "Send the computer to Head Office for inspection");
		link(this.officer.session(), letterId, caseId).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("PREPARED"))
			.andExpect(jsonPath("$.cases", hasSize(1)))
			.andExpect(jsonPath("$.cases[0].id").value(caseId))
			.andExpect(jsonPath("$.cases[0].caseNumber").value("IT-" + YEAR + "-0001"))
			.andExpect(jsonPath("$.cases[0].title").value("Desktop computer will not start"))
			.andExpect(jsonPath("$.cases[0].status").value("REPORTED"));

		// The letter is signed and posted the next day.
		dispatch(this.officer.session(), letterId, TODAY.minusDays(2), "POST").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("SENT"))
			.andExpect(jsonPath("$.sentOn").value(TODAY.minusDays(2).toString()))
			.andExpect(jsonPath("$.deliveryMethod").value("POST"));

		// The case's own timeline now tells the story of the letter.
		timelineOf(caseId).andExpect(jsonPath("$.content[*].type", contains("REPORTED", "LETTER_LINKED", "LETTER_SENT")))
			.andExpect(jsonPath("$.content[1].note").value(described + ". Being prepared."))
			.andExpect(jsonPath("$.content[1].actor.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.content[2].note")
				.value(described + ". Sent on " + TODAY.minusDays(2) + " (POST)."));
		// And so does the letter's history.
		historyOf(letterId).andExpect(jsonPath("$.content[*].type", contains("RECORDED", "CASE_LINKED", "SENT")))
			.andExpect(jsonPath("$.content[1].note").value("IT-" + YEAR + "-0001: Desktop computer will not start"))
			.andExpect(jsonPath("$.content[2].note").value("Sent on " + TODAY.minusDays(2) + " (POST)"));

		// The member of staff who reported the fault can see that the letter has gone out.
		String seenByStaff = lettersOf(this.staff.session(), caseId).andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].registerNumber").value("OUT-" + YEAR + "-0001"))
			.andExpect(jsonPath("$[0].referenceNumber").value("BOR/IT/2026/118"))
			.andExpect(jsonPath("$[0].subject").value("Send the computer to Head Office for inspection"))
			.andExpect(jsonPath("$[0].letterDate").value(DATED.toString()))
			.andExpect(jsonPath("$[0].status").value("SENT"))
			.andExpect(jsonPath("$[0].sentOn").value(TODAY.minusDays(2).toString()))
			.andReturn()
			.getResponse()
			.getContentAsString();
		// They are shown the basic facts and nothing else: no summary, and not who entered it.
		Map<String, Object> shown = JsonPath.read(seenByStaff, "$[0]");
		assertThat(shown.keySet()).containsExactlyInAnyOrder("id", "registerNumber", "direction", "status",
				"referenceNumber", "subject", "letterDate", "correspondent", "receivedOn", "sentOn");
		// The register itself stays closed to them.
		as(this.staff.session(), get(letters() + "/" + letterId)).andExpect(status().isForbidden());
	}

	// --- sending ----------------------------------------------------------------------------

	@Test
	void onlyAnOutgoingLetterIsSentAndItCannotLeaveBeforeItsDateOrInTheFuture() throws Exception {
		String received = incoming("Request for a replacement printer");
		String prepared = outgoing("BOR/IT/2026/118", "Reply");

		dispatch(this.officer.session(), received, TODAY, "POST").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.not-outgoing"));
		asOfficer(put(letters() + "/" + prepared + "/dispatch").content("{}")).andExpect(status().isBadRequest());
		dispatch(this.officer.session(), prepared, TODAY, "PIGEON").andExpect(status().isBadRequest());
		dispatch(this.officer.session(), prepared, TODAY.plusDays(1), "POST").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("letter.date-in-future"));
		dispatch(this.officer.session(), prepared, DATED.minusDays(1), "POST").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.sent-before-dated"));

		asOfficer(get(letters() + "/" + prepared)).andExpect(jsonPath("$.status").value("PREPARED"))
			.andExpect(jsonPath("$.version").value(0));
		historyOf(prepared).andExpect(jsonPath("$.content[*].type", contains("RECORDED")));
	}

	@Test
	void howASentLetterLeftCanBeCorrectedAndTheCorrectionIsOnRecord() throws Exception {
		String caseId = reportCase("Desktop computer will not start");
		String letterId = outgoing("BOR/IT/2026/118", "Reply");
		link(this.officer.session(), letterId, caseId).andExpect(status().isOk());
		dispatch(this.officer.session(), letterId, TODAY.minusDays(2), "POST").andExpect(status().isOk());

		// Sending the same again changes nothing and records nothing.
		dispatch(this.officer.session(), letterId, TODAY.minusDays(2), "POST").andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(1));
		// It was actually handed over a day later.
		dispatch(this.a.administrator().session(), letterId, TODAY.minusDays(1), "BY_HAND").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("SENT"))
			.andExpect(jsonPath("$.sentOn").value(TODAY.minusDays(1).toString()))
			.andExpect(jsonPath("$.deliveryMethod").value("BY_HAND"));
		// The date on the letter cannot be corrected to after it left.
		asOfficer(put(letters() + "/" + letterId).content("""
				{"referenceNumber": "BOR/IT/2026/118", "subject": "Reply", "letterDate": "%s", "correspondent": "c",
				 "version": 2}
				""".formatted(TODAY))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.sent-before-dated"));

		historyOf(letterId)
			.andExpect(jsonPath("$.content[*].type", contains("RECORDED", "CASE_LINKED", "SENT", "DETAILS_CHANGED")))
			.andExpect(jsonPath("$.content[3].note").value("Sent on: " + TODAY.minusDays(2) + " → "
					+ TODAY.minusDays(1) + "; Delivery method: POST → BY_HAND"));
		// The case was told the old date. That entry stays, and a second one corrects it.
		timelineOf(caseId)
			.andExpect(jsonPath("$.content[*].type", contains("REPORTED", "LETTER_LINKED", "LETTER_SENT", "LETTER_SENT")))
			.andExpect(jsonPath("$.content[2].note")
				.value("OUT-" + YEAR + "-0001 (BOR/IT/2026/118): Reply. Sent on " + TODAY.minusDays(2) + " (POST)."))
			.andExpect(jsonPath("$.content[3].note").value("OUT-" + YEAR
					+ "-0001 (BOR/IT/2026/118): Reply. Correction: sent on " + TODAY.minusDays(1) + " (BY_HAND)."))
			.andExpect(jsonPath("$.content[3].actor.displayName").value("Invited Person"));
		lettersOf(this.staff.session(), caseId)
			.andExpect(jsonPath("$[0].sentOn").value(TODAY.minusDays(1).toString()));
	}

	// --- withdrawing ------------------------------------------------------------------------

	@Test
	void anEntryMadeByMistakeIsWithdrawnWithAReasonAndThenLeftAlone() throws Exception {
		String caseId = reportCase("Desktop computer will not start");
		String letterId = outgoing("BOR/IT/2026/118", "Entered twice");
		link(this.officer.session(), letterId, caseId).andExpect(status().isOk());
		String url = letters() + "/" + letterId;

		withdraw(this.officer.session(), letterId, "   ").andExpect(status().isBadRequest());
		withdraw(this.officer.session(), letterId, "  Entered twice by mistake  ").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("WITHDRAWN"))
			.andExpect(jsonPath("$.withdrawnReason").value("Entered twice by mistake"))
			.andExpect(jsonPath("$.registerNumber").value("OUT-" + YEAR + "-0001"));

		// Nothing more can be done to it.
		withdraw(this.officer.session(), letterId, "Again").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.withdrawn"));
		dispatch(this.officer.session(), letterId, TODAY, "POST").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.withdrawn"));
		asOfficer(put(url).content("""
				{"referenceNumber": "BOR/IT/2026/118", "subject": "Changed", "letterDate": "%s", "correspondent": "c",
				 "version": 1}
				""".formatted(DATED))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.withdrawn"));
		link(this.officer.session(), letterId, reportCase("Another case")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.withdrawn"));
		unlink(this.officer.session(), letterId, caseId).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.withdrawn"));

		// It is still in the register, marked for what it is, and its number is not reused.
		asOfficer(get(letters()).param("status", "WITHDRAWN")).andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].subject").value("Entered twice"));
		historyOf(letterId).andExpect(jsonPath("$.content[*].type", contains("RECORDED", "CASE_LINKED", "WITHDRAWN")))
			.andExpect(jsonPath("$.content[2].note").value("Entered twice by mistake"));
		outgoing("BOR/IT/2026/118", "The real one");
		asOfficer(get(letters()).param("q", "The real one"))
			.andExpect(jsonPath("$.content[0].registerNumber").value("OUT-" + YEAR + "-0002"));

		// The case it was filed under is told, and shows it as withdrawn rather than hiding it.
		timelineOf(caseId)
			.andExpect(jsonPath("$.content[*].type", contains("REPORTED", "LETTER_LINKED", "LETTER_WITHDRAWN")))
			.andExpect(jsonPath("$.content[2].note").value("OUT-" + YEAR
					+ "-0001 (BOR/IT/2026/118): Entered twice. Entered by mistake: Entered twice by mistake"));
		lettersOf(this.staff.session(), caseId).andExpect(jsonPath("$[*].status", contains("WITHDRAWN")));
	}

	// --- linking ----------------------------------------------------------------------------

	@Test
	void aLetterCanConcernSeveralCasesAndACaseCanGatherSeveralLetters() throws Exception {
		String first = reportCase("First computer");
		String second = reportCase("Second computer");
		String request = incoming("Two computers have failed");
		String reply = outgoing("BOR/IT/2026/118", "Send both computers in");

		link(this.officer.session(), request, first).andExpect(status().isOk());
		link(this.officer.session(), request, second).andExpect(status().isOk())
			.andExpect(jsonPath("$.cases[*].title", contains("First computer", "Second computer")));
		link(this.officer.session(), reply, first).andExpect(status().isOk());
		// Linking again changes nothing and records nothing.
		link(this.a.administrator().session(), request, first).andExpect(status().isOk())
			.andExpect(jsonPath("$.cases", hasSize(2)));

		// The first case has both letters, oldest letter first; the register shows the links too.
		lettersOf(this.staff.session(), first)
			.andExpect(jsonPath("$[*].subject", contains("Two computers have failed", "Send both computers in")))
			.andExpect(jsonPath("$[0].status").value("RECEIVED"))
			.andExpect(jsonPath("$[0].receivedOn").value(TODAY.minusDays(4).toString()));
		asOfficer(get(letters()).param("direction", "INCOMING"))
			.andExpect(jsonPath("$.content[0].cases[*].title", contains("First computer", "Second computer")));
		timelineOf(first).andExpect(jsonPath("$.content[*].type", contains("REPORTED", "LETTER_LINKED", "LETTER_LINKED")))
			.andExpect(jsonPath("$.content[1].note").value("IN-" + YEAR
					+ "-0001 (PRC/ADM/2026/45): Two computers have failed. Received on " + TODAY.minusDays(4) + "."));

		// A link made by mistake is taken off again.
		unlink(this.officer.session(), request, second).andExpect(status().isOk())
			.andExpect(jsonPath("$.cases[*].title", contains("First computer")));
		lettersOf(this.staff.session(), second).andExpect(jsonPath("$", empty()));
		timelineOf(second)
			.andExpect(jsonPath("$.content[*].type", contains("REPORTED", "LETTER_LINKED", "LETTER_UNLINKED")))
			.andExpect(jsonPath("$.content[2].note").value("IN-" + YEAR + "-0001 (PRC/ADM/2026/45): Two computers have failed"));
		unlink(this.officer.session(), request, second).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("letter.case-not-linked"));
		// It can be linked again afterwards.
		link(this.officer.session(), request, second).andExpect(status().isOk())
			.andExpect(jsonPath("$.cases", hasSize(2)));
		historyOf(request).andExpect(jsonPath("$.content[*].type",
				contains("RECORDED", "CASE_LINKED", "CASE_LINKED", "CASE_UNLINKED", "CASE_LINKED")));

		link(this.officer.session(), request, UUID.randomUUID().toString()).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		link(this.officer.session(), UUID.randomUUID().toString(), first).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("letter.not-found"));
	}

	/** A letter may arrive, or be filed, after the case it concerns is over. */
	@Test
	void aLetterCanBeLinkedToAFinishedCase() throws Exception {
		String caseId = reportCase("Desktop computer will not start");
		asOfficer(post(cases() + "/" + caseId + "/status")
			.content("{\"status\": \"CANCELLED\", \"note\": \"Started working again\"}")).andExpect(status().isOk());

		link(this.officer.session(), incoming("Acknowledgement"), caseId).andExpect(status().isOk())
			.andExpect(jsonPath("$.cases[0].status").value("CANCELLED"));
	}

	// --- who may do what --------------------------------------------------------------------

	@Test
	void whoeverCanSeeACaseSeesItsLettersButOnlyThoseWhoKeepTheRegisterChangeThem() throws Exception {
		JoinedMember colleague = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember managerElsewhere = TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER");
		String caseId = reportCase("Desktop computer will not start");
		String letterId = outgoing("BOR/IT/2026/118", "Reply");
		link(this.officer.session(), letterId, caseId).andExpect(status().isOk());

		// The reporter, IT staff and the administrator see the case, so they see its letters.
		for (MockHttpSession reader : new MockHttpSession[] { this.staff.session(), this.officer.session(),
				this.a.administrator().session() }) {
			lettersOf(reader, caseId).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)));
		}
		// A colleague and a manager of another department cannot see the case at all.
		for (MockHttpSession outsider : new MockHttpSession[] { colleague.session(), managerElsewhere.session() }) {
			lettersOf(outsider, caseId).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("case.not-found"));
		}
		this.mockMvc.perform(get(cases() + "/" + caseId + "/letters")).andExpect(status().isUnauthorized());

		// Seeing a letter on your case does not let you do anything to it.
		link(this.staff.session(), letterId, caseId).andExpect(status().isForbidden());
		unlink(this.staff.session(), letterId, caseId).andExpect(status().isForbidden());
		dispatch(this.staff.session(), letterId, TODAY, "POST").andExpect(status().isForbidden());
		withdraw(this.staff.session(), letterId, "Not wanted").andExpect(status().isForbidden());
		dispatch(managerElsewhere.session(), letterId, TODAY, "POST").andExpect(status().isForbidden());

		asOfficer(get(letters() + "/" + letterId)).andExpect(jsonPath("$.status").value("PREPARED"))
			.andExpect(jsonPath("$.cases", hasSize(1)));
	}

	// --- institutions stay apart ------------------------------------------------------------

	@Test
	void lettersAndCasesOfDifferentInstitutionsCannotBeLinkedOrSeenTogether() throws Exception {
		Institution b = TestInstitutions.createActive(this.mockMvc);
		MockHttpSession adminOfB = b.administrator().session();
		String caseOfA = reportCase("A's case");
		String letterOfA = outgoing("BOR/IT/2026/118", "A's letter");
		link(this.officer.session(), letterOfA, caseOfA).andExpect(status().isOk());
		String caseOfB = reportCase(b, adminOfB, "B's case");
		String letterOfB = outgoing(b, adminOfB, "DOP/IT/2026/7", "B's letter");

		// B's letter cannot be filed under A's case, nor A's letter under B's case.
		as(adminOfB, put(base(b) + "/letters/" + letterOfB + "/cases/" + caseOfA)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		link(this.officer.session(), letterOfA, caseOfB).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		// B cannot reach A's letter or the letters of A's case, through either address.
		as(adminOfB, put(base(b) + "/letters/" + letterOfA + "/cases/" + caseOfB)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("letter.not-found"));
		as(adminOfB, put(base(b) + "/letters/" + letterOfA + "/dispatch")
			.content("{\"sentOn\": \"%s\", \"deliveryMethod\": \"POST\"}".formatted(TODAY))).andExpect(status().isNotFound());
		as(adminOfB, post(base(b) + "/letters/" + letterOfA + "/withdraw").content("{\"reason\": \"Mine now\"}"))
			.andExpect(status().isNotFound());
		as(adminOfB, get(base(b) + "/cases/" + caseOfA + "/letters")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		as(adminOfB, get(cases() + "/" + caseOfA + "/letters")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(adminOfB, delete(letters() + "/" + letterOfA + "/cases/" + caseOfA)).andExpect(status().isNotFound());

		lettersOf(this.staff.session(), caseOfA).andExpect(jsonPath("$[*].subject", contains("A's letter")));
		asOfficer(get(letters() + "/" + letterOfA)).andExpect(jsonPath("$.status").value("PREPARED"));
		// The database refuses a link across institutions too, even for SQL that skips the application.
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, b.id(),
					() -> this.jdbcTemplate.update("""
							INSERT INTO letter_case_link (institution_id, letter_id, case_id, linked_by, created_by, updated_by)
							SELECT l.institution_id, l.id, ?, l.recorded_by, l.created_by, l.created_by
							  FROM letter l WHERE l.id = ?
							""", UUID.fromString(caseOfA), UUID.fromString(letterOfB))))
			.rootCause()
			.hasMessageContaining("fk_letter_case_link_case");
		Long linksSeenByB = TestData.inInstitution(this.transactionTemplate, b.id(),
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM letter_case_link", Long.class));
		assertThat(linksSeenByB).isZero();
	}

	/** The rules for links hold even for SQL that skips the application. */
	@Test
	void theDatabaseKeepsLinksUniqueAndNeverLetsThemBeDeleted() throws Exception {
		String caseId = reportCase("Desktop computer will not start");
		String letterId = outgoing("BOR/IT/2026/118", "Reply");
		link(this.officer.session(), letterId, caseId).andExpect(status().isOk());

		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update("""
							INSERT INTO letter_case_link (institution_id, letter_id, case_id, linked_by, created_by, updated_by)
							SELECT institution_id, letter_id, case_id, linked_by, created_by, updated_by FROM letter_case_link
							""")))
			.rootCause()
			.hasMessageContaining("uq_letter_case_link_current");
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update("DELETE FROM letter_case_link")))
			.rootCause()
			.hasMessageContaining("permission denied");
		// A removed link stays on record.
		unlink(this.officer.session(), letterId, caseId).andExpect(status().isOk());
		List<Map<String, Object>> rows = TestData.inInstitution(this.transactionTemplate, this.a.id(),
				() -> this.jdbcTemplate.queryForList("SELECT removed_by, removed_at FROM letter_case_link"));
		assertThat(rows).hasSize(1);
		assertThat(rows.get(0)).containsEntry("removed_by", this.officer.membershipId());
		assertThat(rows.get(0).get("removed_at")).isNotNull();
	}

}
