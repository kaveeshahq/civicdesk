package com.civicdesk.correspondence;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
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
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The correspondence register, end to end. Two institutions exist in every test, so each one
 * doubles as a check that they stay apart.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class LetterApiIT {

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Colombo"));

	private static final int YEAR = TODAY.getYear();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private Institution a;

	private Institution b;

	private JoinedMember officer;

	@BeforeEach
	void twoActiveInstitutionsAndAnItOfficer() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
	}

	private static String letters(Institution institution) {
		return "/api/v1/institutions/" + institution.id() + "/letters";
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

	/** An incoming letter dated a few days ago and received yesterday. */
	private static String incoming(String reference, String subject) {
		return """
				{"direction": "INCOMING", "referenceNumber": "%s", "subject": "%s", "letterDate": "%s",
				 "correspondent": "Polonnaruwa Rehabilitation Centre", "receivedOn": "%s", "deliveryMethod": "POST",
				 "summary": "Asks Head Office for help."}
				""".formatted(reference, subject, TODAY.minusDays(5), TODAY.minusDays(1));
	}

	private static String outgoing(String reference, String subject) {
		return """
				{"direction": "OUTGOING", "referenceNumber": "%s", "subject": "%s", "letterDate": "%s",
				 "correspondent": "Officer in Charge, Polonnaruwa Rehabilitation Centre"}
				""".formatted(reference, subject, TODAY);
	}

	// --- entering letters -------------------------------------------------------------------

	@Test
	void anIncomingLetterIsEnteredInTheRegister() throws Exception {
		ResultActions created = asOfficer(
				post(letters(this.a)).content(incoming("PRC/ADM/2026/45", "Request for a replacement printer")));

		created.andExpect(status().isCreated())
			.andExpect(header().string("Location", endsWith("/letters/" + JsonPath
				.<String>read(created.andReturn().getResponse().getContentAsString(), "$.id"))))
			.andExpect(jsonPath("$.registerNumber").value("IN-" + YEAR + "-0001"))
			.andExpect(jsonPath("$.direction").value("INCOMING"))
			.andExpect(jsonPath("$.status").value("RECEIVED"))
			.andExpect(jsonPath("$.referenceNumber").value("PRC/ADM/2026/45"))
			.andExpect(jsonPath("$.subject").value("Request for a replacement printer"))
			.andExpect(jsonPath("$.letterDate").value(TODAY.minusDays(5).toString()))
			.andExpect(jsonPath("$.correspondent").value("Polonnaruwa Rehabilitation Centre"))
			.andExpect(jsonPath("$.receivedOn").value(TODAY.minusDays(1).toString()))
			.andExpect(jsonPath("$.deliveryMethod").value("POST"))
			.andExpect(jsonPath("$.summary").value("Asks Head Office for help."))
			.andExpect(jsonPath("$.sentOn").doesNotExist())
			.andExpect(jsonPath("$.recordedBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.recordedBy.displayName").value("Invited Person"))
			.andExpect(jsonPath("$.version").value(0));
		String id = id(created);

		asOfficer(get(letters(this.a) + "/" + id)).andExpect(status().isOk())
			.andExpect(jsonPath("$.registerNumber").value("IN-" + YEAR + "-0001"));
		asOfficer(get(letters(this.a) + "/" + id + "/history")).andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].type", contains("RECORDED")))
			.andExpect(jsonPath("$.content[0].actor.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.content[0].occurredAt").isNotEmpty());
	}

	@Test
	void anOutgoingLetterIsEnteredAsPreparedAndMayBeDatedAhead() throws Exception {
		asOfficer(post(letters(this.a)).content("""
				{"direction": "OUTGOING", "referenceNumber": "  BOR/IT/2026/118  ",
				 "subject": "Sending a computer to Head Office for inspection", "letterDate": "%s",
				 "correspondent": "Officer in Charge, Polonnaruwa Rehabilitation Centre"}
				""".formatted(TODAY.plusDays(2)))).andExpect(status().isCreated())
			.andExpect(jsonPath("$.registerNumber").value("OUT-" + YEAR + "-0001"))
			.andExpect(jsonPath("$.status").value("PREPARED"))
			.andExpect(jsonPath("$.referenceNumber").value("BOR/IT/2026/118"))
			.andExpect(jsonPath("$.letterDate").value(TODAY.plusDays(2).toString()))
			.andExpect(jsonPath("$.receivedOn").doesNotExist())
			.andExpect(jsonPath("$.sentOn").doesNotExist())
			.andExpect(jsonPath("$.deliveryMethod").doesNotExist());
	}

	@Test
	void anEntryMustContainWhatItsKindOfLetterRequires() throws Exception {
		String dated = "\"letterDate\": \"" + TODAY.minusDays(2) + "\"";
		String received = "\"receivedOn\": \"" + TODAY.minusDays(1) + "\"";

		// Missing or malformed altogether.
		asOfficer(post(letters(this.a)).content("{}")).andExpect(status().isBadRequest());
		asOfficer(post(letters(this.a))
			.content("{\"direction\": \"SIDEWAYS\", \"subject\": \"s\", " + dated + ", \"correspondent\": \"c\"}"))
			.andExpect(status().isBadRequest());
		asOfficer(post(letters(this.a)).content(
				"{\"direction\": \"INCOMING\", \"subject\": \"  \", " + dated + ", \"correspondent\": \"c\", " + received + "}"))
			.andExpect(status().isBadRequest());
		asOfficer(post(letters(this.a)).content("{\"direction\": \"INCOMING\", \"subject\": \"" + "x".repeat(301)
				+ "\", " + dated + ", \"correspondent\": \"c\", " + received + "}"))
			.andExpect(status().isBadRequest());
		// What each kind of letter needs.
		asOfficer(post(letters(this.a))
			.content("{\"direction\": \"OUTGOING\", \"subject\": \"s\", " + dated + ", \"correspondent\": \"c\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("letter.reference-required"));
		asOfficer(post(letters(this.a))
			.content("{\"direction\": \"INCOMING\", \"subject\": \"s\", " + dated + ", \"correspondent\": \"c\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("letter.received-date-required"));
		asOfficer(post(letters(this.a)).content("{\"direction\": \"OUTGOING\", \"referenceNumber\": \"BOR/1\","
				+ " \"subject\": \"s\", " + dated + ", \"correspondent\": \"c\", " + received + "}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("letter.incoming-only-detail"));
		asOfficer(post(letters(this.a)).content("{\"direction\": \"INCOMING\", \"subject\": \"s\", \"letterDate\": \""
				+ TODAY.plusDays(1) + "\", \"correspondent\": \"c\", " + received + "}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("letter.date-in-future"));

		// Nothing was entered, and no register number was used up by the attempts.
		asOfficer(get(letters(this.a))).andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(post(letters(this.a)).content(outgoing("BOR/IT/2026/1", "The first real letter")))
			.andExpect(jsonPath("$.registerNumber").value("OUT-" + YEAR + "-0001"));
		// An incoming letter does not have to carry a reference.
		asOfficer(post(letters(this.a))
			.content("{\"direction\": \"INCOMING\", \"subject\": \"s\", " + dated + ", \"correspondent\": \"c\", " + received + "}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.referenceNumber").doesNotExist());
	}

	// --- register numbers -------------------------------------------------------------------

	@Test
	void registerNumbersRunInOrderSeparatelyForEachDirectionAndEachInstitution() throws Exception {
		MockHttpSession adminOfB = this.b.administrator().session();

		asOfficer(post(letters(this.a)).content(incoming("X/1", "In one")))
			.andExpect(jsonPath("$.registerNumber").value("IN-" + YEAR + "-0001"));
		asOfficer(post(letters(this.a)).content(incoming("X/2", "In two")))
			.andExpect(jsonPath("$.registerNumber").value("IN-" + YEAR + "-0002"));
		asOfficer(post(letters(this.a)).content(outgoing("BOR/1", "Out one")))
			.andExpect(jsonPath("$.registerNumber").value("OUT-" + YEAR + "-0001"));
		// Institution B has its own register, starting from 1.
		as(adminOfB, post(letters(this.b)).content(incoming("Y/1", "B's first")))
			.andExpect(jsonPath("$.registerNumber").value("IN-" + YEAR + "-0001"));
		asOfficer(post(letters(this.a)).content(incoming("X/3", "In three")))
			.andExpect(jsonPath("$.registerNumber").value("IN-" + YEAR + "-0003"));
	}

	/** Several officers enter letters at the same instant: every entry gets its own number, with none skipped. */
	@Test
	void lettersEnteredAtTheSameMomentNeverShareANumber() throws Exception {
		int entries = 10;
		List<JoinedMember> officers = List.of(this.officer, TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER"),
				TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER"));
		CountDownLatch start = new CountDownLatch(1);
		List<Future<String>> pending = new ArrayList<>();

		try (ExecutorService executor = Executors.newFixedThreadPool(entries)) {
			for (int i = 0; i < entries; i++) {
				MockHttpSession session = officers.get(i % officers.size()).session();
				String body = outgoing("BOR/IT/2026/" + i, "Simultaneous " + i);
				pending.add(executor.submit(() -> {
					start.await();
					String response = as(session, post(letters(this.a)).content(body)).andExpect(status().isCreated())
						.andReturn()
						.getResponse()
						.getContentAsString();
					return JsonPath.<String>read(response, "$.registerNumber");
				}));
			}
			start.countDown();

			List<String> numbers = new ArrayList<>();
			for (Future<String> result : pending) {
				numbers.add(result.get());
			}
			List<String> expected = new ArrayList<>();
			for (int n = 1; n <= entries; n++) {
				expected.add("OUT-%d-%04d".formatted(YEAR, n));
			}
			assertThat(numbers).containsExactlyInAnyOrderElementsOf(expected);
		}
	}

	// --- who may use the register -----------------------------------------------------------

	@Test
	void onlyItStaffAndAdministratorsSeeAndKeepTheRegister() throws Exception {
		JoinedMember staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember manager = TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER");
		String id = id(asOfficer(post(letters(this.a)).content(incoming("X/1", "A letter"))));
		String correction = "{\"subject\": \"Changed\", \"letterDate\": \"%s\", \"correspondent\": \"c\","
			.formatted(TODAY.minusDays(5)) + " \"receivedOn\": \"%s\", \"version\": 0}".formatted(TODAY.minusDays(1));

		for (MockHttpSession outsider : new MockHttpSession[] { staff.session(), manager.session() }) {
			as(outsider, get(letters(this.a))).andExpect(status().isForbidden());
			as(outsider, get(letters(this.a) + "/" + id)).andExpect(status().isForbidden());
			as(outsider, get(letters(this.a) + "/" + id + "/history")).andExpect(status().isForbidden());
			as(outsider, post(letters(this.a)).content(incoming("X/2", "Planted"))).andExpect(status().isForbidden());
			as(outsider, put(letters(this.a) + "/" + id).content(correction)).andExpect(status().isForbidden());
		}
		this.mockMvc.perform(get(letters(this.a))).andExpect(status().isUnauthorized());
		// The platform administrator has no way into an institution's register either.
		as(TestSessions.signInAsAdmin(this.mockMvc), get(letters(this.a))).andExpect(status().isForbidden());

		// The institution's administrator keeps the register too.
		as(this.a.administrator().session(), post(letters(this.a)).content(outgoing("BOR/1", "From the administrator")))
			.andExpect(status().isCreated());
		as(this.a.administrator().session(), get(letters(this.a))).andExpect(jsonPath("$.content", hasSize(2)));
		asOfficer(get(letters(this.a) + "/" + id)).andExpect(jsonPath("$.subject").value("A letter"));
	}

	// --- finding letters --------------------------------------------------------------------

	@Test
	void theRegisterCanBeSearchedFilteredAndSorted() throws Exception {
		asOfficer(post(letters(this.a)).content(incoming("PRC/ADM/2026/45", "Request for a replacement printer")));
		asOfficer(post(letters(this.a)).content(outgoing("BOR/IT/2026/118", "Sending a computer for inspection")));
		asOfficer(post(letters(this.a)).content("""
				{"direction": "INCOMING", "subject": "Quotation for toner", "letterDate": "%s",
				 "correspondent": "Lanka Office Supplies (Pvt) Ltd", "receivedOn": "%s"}
				""".formatted(TODAY.minusDays(30), TODAY.minusDays(28))));

		// Most recently entered first.
		asOfficer(get(letters(this.a))).andExpect(jsonPath("$.content[*].subject", contains("Quotation for toner",
				"Sending a computer for inspection", "Request for a replacement printer")))
			.andExpect(jsonPath("$.page.totalElements").value(3));
		asOfficer(get(letters(this.a)).param("direction", "OUTGOING"))
			.andExpect(jsonPath("$.content[*].referenceNumber", contains("BOR/IT/2026/118")));
		asOfficer(get(letters(this.a)).param("status", "RECEIVED")).andExpect(jsonPath("$.content", hasSize(2)));
		asOfficer(get(letters(this.a)).param("datedFrom", TODAY.minusDays(6).toString()))
			.andExpect(jsonPath("$.content", hasSize(2)));
		asOfficer(get(letters(this.a)).param("datedTo", TODAY.minusDays(6).toString()))
			.andExpect(jsonPath("$.content[*].subject", contains("Quotation for toner")));
		asOfficer(get(letters(this.a)).param("datedFrom", TODAY.minusDays(6).toString())
			.param("datedTo", TODAY.minusDays(3).toString()))
			.andExpect(jsonPath("$.content[*].subject", contains("Request for a replacement printer")));

		// Text is looked for in the subject, both numbers and who the letter is from or to.
		asOfficer(get(letters(this.a)).param("q", "REPLACEMENT")).andExpect(jsonPath("$.content", hasSize(1)));
		asOfficer(get(letters(this.a)).param("q", "it/2026/118"))
			.andExpect(jsonPath("$.content[*].subject", contains("Sending a computer for inspection")));
		asOfficer(get(letters(this.a)).param("q", "OUT-" + YEAR)).andExpect(jsonPath("$.content", hasSize(1)));
		asOfficer(get(letters(this.a)).param("q", "office supplies"))
			.andExpect(jsonPath("$.content[*].subject", contains("Quotation for toner")));
		asOfficer(get(letters(this.a)).param("q", "100%")).andExpect(jsonPath("$.content", hasSize(0)));

		asOfficer(get(letters(this.a)).param("sort", "letterDate,asc"))
			.andExpect(jsonPath("$.content[0].subject").value("Quotation for toner"));
		asOfficer(get(letters(this.a)).param("sort", "summary")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
		asOfficer(get(letters(this.a)).param("datedFrom", "last week")).andExpect(status().isBadRequest());
		asOfficer(get(letters(this.a) + "/" + UUID.randomUUID())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("letter.not-found"));
	}

	// --- correcting an entry ----------------------------------------------------------------

	@Test
	void correctingAnEntryRecordsWhatChangedAndWhoChangedIt() throws Exception {
		String id = id(asOfficer(post(letters(this.a)).content(incoming("PRC/ADM/2026/45", "Request for a printer"))));
		String url = letters(this.a) + "/" + id;
		String corrected = """
				{"referenceNumber": "PRC/ADM/2026/54", "subject": "Request for a replacement printer",
				 "letterDate": "%s", "correspondent": "Polonnaruwa Rehabilitation Centre", "receivedOn": "%s",
				 "deliveryMethod": "POST", "summary": "Asks Head Office for help.", "version": %d}
				""";
		String day = TODAY.minusDays(5).toString();
		String arrived = TODAY.minusDays(1).toString();

		as(this.a.administrator().session(), put(url).content(corrected.formatted(day, arrived, 0)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.referenceNumber").value("PRC/ADM/2026/54"))
			.andExpect(jsonPath("$.subject").value("Request for a replacement printer"))
			.andExpect(jsonPath("$.registerNumber").value("IN-" + YEAR + "-0001"))
			.andExpect(jsonPath("$.version").value(1))
			// Still shown as entered by the officer who first recorded it.
			.andExpect(jsonPath("$.recordedBy.membershipId").value(this.officer.membershipId().toString()));

		// Someone still looking at the old version is told, and nothing is overwritten.
		asOfficer(put(url).content(corrected.formatted(day, arrived, 0))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.stale-version"));
		// Sending the same details again changes nothing and records nothing.
		asOfficer(put(url).content(corrected.formatted(day, arrived, 1))).andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(1));
		// A correction that breaks the rules is refused and leaves the entry alone.
		asOfficer(put(url).content(corrected.formatted(TODAY.plusDays(3), arrived, 1)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("letter.date-in-future"));
		asOfficer(put(url).content("{\"subject\": \"No version\", \"letterDate\": \"" + day
				+ "\", \"correspondent\": \"c\", \"receivedOn\": \"" + arrived + "\"}"))
			.andExpect(status().isBadRequest());

		asOfficer(get(url)).andExpect(jsonPath("$.letterDate").value(day)).andExpect(jsonPath("$.version").value(1));
		asOfficer(get(url + "/history")).andExpect(jsonPath("$.content[*].type", contains("RECORDED", "DETAILS_CHANGED")))
			.andExpect(jsonPath("$.content[1].note").value("Reference number: PRC/ADM/2026/45 → PRC/ADM/2026/54;"
					+ " Subject: Request for a printer → Request for a replacement printer"))
			.andExpect(jsonPath("$.content[1].actor.displayName").value("Invited Person"))
			.andExpect(jsonPath("$.page.totalElements").value(2));
		asOfficer(get(url + "/history").param("sort", "occurredAt,desc"))
			.andExpect(jsonPath("$.content[*].type", contains("DETAILS_CHANGED", "RECORDED")));
		asOfficer(get(url + "/history").param("sort", "note")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
	}

	// --- institutions stay apart ------------------------------------------------------------

	@Test
	void anotherInstitutionsLettersCannotBeSeenOrChangedByAnyone() throws Exception {
		String letterOfA = id(asOfficer(post(letters(this.a)).content(incoming("A/1", "A's confidential letter"))));
		MockHttpSession adminOfB = this.b.administrator().session();
		String change = "{\"subject\": \"Taken over\", \"letterDate\": \"%s\", \"correspondent\": \"c\","
			.formatted(TODAY.minusDays(5)) + " \"receivedOn\": \"%s\", \"version\": 0}".formatted(TODAY.minusDays(1));

		as(adminOfB, get(letters(this.b))).andExpect(jsonPath("$.content", hasSize(0)));
		// Through their own institution's address: the letter is not in their register.
		as(adminOfB, get(letters(this.b) + "/" + letterOfA)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("letter.not-found"));
		as(adminOfB, get(letters(this.b) + "/" + letterOfA + "/history")).andExpect(status().isNotFound());
		as(adminOfB, put(letters(this.b) + "/" + letterOfA).content(change)).andExpect(status().isNotFound());
		// Through A's address: they are not a member of A.
		as(adminOfB, get(letters(this.a))).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(adminOfB, get(letters(this.a) + "/" + letterOfA)).andExpect(status().isNotFound());
		as(adminOfB, post(letters(this.a)).content(incoming("B/1", "Planted"))).andExpect(status().isNotFound());

		asOfficer(get(letters(this.a))).andExpect(jsonPath("$.content[*].subject", contains("A's confidential letter")));
	}

	/** The database itself keeps the registers, their histories and their numbering apart. */
	@Test
	void theDatabaseKeepsRegistersApartForPlainSql() throws Exception {
		String letterOfA = id(asOfficer(post(letters(this.a)).content(incoming("A/1", "A's letter"))));
		as(this.b.administrator().session(), post(letters(this.b)).content(incoming("B/1", "B's letter")))
			.andExpect(status().isCreated());

		List<String> subjectsSeenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForList("SELECT subject FROM letter", String.class));
		Long historySeenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM letter_activity", Long.class));
		Long countersSeenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM letter_register_number", Long.class));
		Integer changedByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.update("UPDATE letter SET subject = 'Taken over'"));
		Long seenByNobody = this.transactionTemplate
			.execute((status) -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM letter", Long.class));

		assertThat(subjectsSeenByB).containsExactly("B's letter");
		assertThat(historySeenByB).isEqualTo(1);
		assertThat(countersSeenByB).isEqualTo(1);
		assertThat(changedByB).isEqualTo(1);
		assertThat(seenByNobody).isZero();
		asOfficer(get(letters(this.a) + "/" + letterOfA)).andExpect(jsonPath("$.subject").value("A's letter"));
	}

	/** An entry's history can be added to but never rewritten or erased, and no entry can be deleted. */
	@Test
	void theRegisterAndItsHistoryCannotBeErased() throws Exception {
		id(asOfficer(post(letters(this.a)).content(incoming("A/1", "A letter with a history"))));

		for (String attempt : new String[] { "UPDATE letter_activity SET note = 'rewritten'",
				"DELETE FROM letter_activity", "DELETE FROM letter", "DELETE FROM letter_register_number" }) {
			Assertions
				.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
						() -> this.jdbcTemplate.update(attempt)))
				.as(attempt)
				.rootCause()
				.hasMessageContaining("permission denied");
		}
	}

	/** The rules of the register hold even for SQL that skips the application. */
	@Test
	void theDatabaseHoldsTheRulesOfTheRegisterItself() throws Exception {
		UUID received = UUID.fromString(id(asOfficer(post(letters(this.a)).content(incoming("A/1", "Incoming")))));
		UUID prepared = UUID.fromString(id(asOfficer(post(letters(this.a)).content(outgoing("BOR/1", "Outgoing")))));

		refused("UPDATE letter SET status = 'PREPARED' WHERE id = ?", received, "ck_letter_status");
		refused("UPDATE letter SET received_on = NULL WHERE id = ?", received, "ck_letter_received_on");
		refused("UPDATE letter SET reference_number = NULL WHERE id = ?", prepared, "ck_letter_outgoing_reference");
		refused("UPDATE letter SET sent_on = current_date WHERE id = ?", prepared, "ck_letter_sent_on");
		refused("UPDATE letter SET status = 'SENT' WHERE id = ?", prepared, "ck_letter_sent_on");
		refused("UPDATE letter SET status = 'WITHDRAWN' WHERE id = ?", prepared, "ck_letter_withdrawn_reason");
		refused("UPDATE letter SET subject = '  ' WHERE id = ?", prepared, "ck_letter_subject");
	}

	private void refused(String sql, UUID letterId, String constraint) {
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update(sql, letterId)))
			.as(sql)
			.rootCause()
			.hasMessageContaining(constraint);
	}

}
