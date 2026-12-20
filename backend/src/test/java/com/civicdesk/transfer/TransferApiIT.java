package com.civicdesk.transfer;

import java.time.Year;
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
 * Asking for equipment transfers, finding them and correcting them, end to end: the
 * application and its real database. Covers what a transfer must say, who may do what, and
 * that one institution's transfers stay out of every other institution's reach.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class TransferApiIT {

	private static final int YEAR = Year.now(ZoneId.of("Asia/Colombo")).getValue();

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

	private String polonnaruwa;

	@BeforeEach
	void twoInstitutionsAnItOfficerAndTwoLocations() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		this.headOffice = location(this.a, "HO", "Head Office");
		this.polonnaruwa = location(this.a, "POL", "Polonnaruwa Rehabilitation Centre");
	}

	private static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	private static String transfers(Institution institution) {
		return base(institution) + "/transfers";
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

	private static String at(String locationId) {
		return "{\"locationId\": \"" + locationId + "\"}";
	}

	private static String outside(String place) {
		return "{\"place\": \"" + place + "\"}";
	}

	/** A transfer of the given item between the two given ends, each written as JSON. */
	private static String transfer(String item, String from, String to) {
		return """
				{"itemDescription": "%s", "itemIdentifier": "BOR/INV/2021/0456", "accessories": "Power cable",
				 "reason": "For inspection at Head Office.", "from": %s, "to": %s}
				""".formatted(item, from, to);
	}

	private String toHeadOffice(String item) {
		return transfer(item, at(this.polonnaruwa), at(this.headOffice));
	}

	// --- asking for a transfer -------------------------------------------------------------

	@Test
	void aTransferIsAskedForBetweenTwoLocations() throws Exception {
		ResultActions created = asOfficer(post(transfers(this.a)).content("""
				{"itemDescription": "  Desktop computer, Dell OptiPlex 3080  ", "itemIdentifier": "BOR/INV/2021/0456",
				 "accessories": "Power cable and keyboard",
				 "reason": "For inspection at Head Office, as asked in letter BOR/IT/2026/118.",
				 "from": %s, "to": %s}
				""".formatted(at(this.polonnaruwa), at(this.headOffice))));

		created.andExpect(status().isCreated())
			.andExpect(header().string("Location", endsWith("/transfers/" + JsonPath
				.<String>read(created.andReturn().getResponse().getContentAsString(), "$.id"))))
			.andExpect(jsonPath("$.transferNumber").value("TR-" + YEAR + "-0001"))
			.andExpect(jsonPath("$.status").value("REQUESTED"))
			.andExpect(jsonPath("$.itemDescription").value("Desktop computer, Dell OptiPlex 3080"))
			.andExpect(jsonPath("$.itemIdentifier").value("BOR/INV/2021/0456"))
			.andExpect(jsonPath("$.accessories").value("Power cable and keyboard"))
			.andExpect(jsonPath("$.reason").value("For inspection at Head Office, as asked in letter BOR/IT/2026/118."))
			.andExpect(jsonPath("$.from.locationId").value(this.polonnaruwa))
			.andExpect(jsonPath("$.from.code").value("POL"))
			.andExpect(jsonPath("$.from.name").value("Polonnaruwa Rehabilitation Centre"))
			.andExpect(jsonPath("$.from.outside").value(false))
			.andExpect(jsonPath("$.to.locationId").value(this.headOffice))
			.andExpect(jsonPath("$.to.name").value("Head Office"))
			.andExpect(jsonPath("$.requestedBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.requestedBy.displayName").value("Invited Person"))
			.andExpect(jsonPath("$.version").value(0));
		String id = id(created);

		asOfficer(get(transfers(this.a) + "/" + id)).andExpect(status().isOk())
			.andExpect(jsonPath("$.transferNumber").value("TR-" + YEAR + "-0001"));
		asOfficer(get(transfers(this.a) + "/" + id + "/history")).andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].type", contains("REQUESTED")))
			.andExpect(jsonPath("$.content[0].actor.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.content[0].occurredAt").isNotEmpty());
	}

	@Test
	void anEndOfTheJourneyMayBeAnOutsidePlaceWrittenInWords() throws Exception {
		asOfficer(post(transfers(this.a))
			.content(transfer("Laser printer", at(this.headOffice), outside("  ABC Computers, Colombo 03  "))))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.to.outside").value(true))
			.andExpect(jsonPath("$.to.name").value("ABC Computers, Colombo 03"))
			.andExpect(jsonPath("$.to.locationId").doesNotExist())
			.andExpect(jsonPath("$.to.code").doesNotExist())
			.andExpect(jsonPath("$.from.outside").value(false));
		asOfficer(post(transfers(this.a))
			.content(transfer("Laser printer", outside("ABC Computers, Colombo 03"), at(this.headOffice))))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.from.outside").value(true))
			.andExpect(jsonPath("$.to.name").value("Head Office"));
	}

	@Test
	void aTransferMustSayWhatIsMovingWhyAndBetweenWhichPlaces() throws Exception {
		String here = at(this.headOffice);
		String there = at(this.polonnaruwa);

		// Missing or malformed altogether.
		asOfficer(post(transfers(this.a)).content("{}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(post(transfers(this.a)).content(transfer("   ", there, here))).andExpect(status().isBadRequest());
		asOfficer(post(transfers(this.a)).content(transfer("x".repeat(301), there, here)))
			.andExpect(status().isBadRequest());
		asOfficer(post(transfers(this.a)).content("""
				{"itemDescription": "Monitor", "reason": "  ", "from": %s, "to": %s}
				""".formatted(there, here))).andExpect(status().isBadRequest());
		asOfficer(post(transfers(this.a)).content("""
				{"itemDescription": "Monitor", "reason": "Repair", "from": %s}
				""".formatted(there))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("to"));
		asOfficer(post(transfers(this.a)).content(transfer("Monitor", there, outside("x".repeat(201)))))
			.andExpect(status().isBadRequest());
		asOfficer(post(transfers(this.a)).content(transfer("Monitor", "{\"locationId\": \"not-an-id\"}", here)))
			.andExpect(status().isBadRequest());
		// Each end is named exactly one way.
		asOfficer(post(transfers(this.a)).content(transfer("Monitor", "{}", here))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("transfer.place-invalid"));
		asOfficer(post(transfers(this.a)).content(transfer("Monitor", there, "{\"place\": \"   \"}")))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("transfer.place-invalid"));
		asOfficer(post(transfers(this.a)).content(transfer("Monitor", there,
				"{\"locationId\": \"" + this.headOffice + "\", \"place\": \"Head Office\"}")))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("transfer.place-invalid"));
		// Journeys that make no sense.
		asOfficer(post(transfers(this.a)).content(transfer("Monitor", here, here))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("transfer.same-place"));
		asOfficer(post(transfers(this.a)).content(transfer("Monitor", outside("Shop A"), outside("Shop B"))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("transfer.both-outside"));
		// Places that cannot be used.
		asOfficer(post(transfers(this.a)).content(transfer("Monitor", at(UUID.randomUUID().toString()), here)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("location.not-found"));
		String closed = location(this.a, "OLD", "Closed centre");
		as(this.a.administrator().session(), post(base(this.a) + "/locations/" + closed + "/deactivate"))
			.andExpect(status().isOk());
		asOfficer(post(transfers(this.a)).content(transfer("Monitor", here, at(closed))))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("location.inactive"));

		// Nothing was recorded, and no transfer number was used up by the attempts.
		asOfficer(get(transfers(this.a))).andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(post(transfers(this.a)).content(toHeadOffice("The first real transfer")))
			.andExpect(jsonPath("$.transferNumber").value("TR-" + YEAR + "-0001"));
		// The serial number and the accessories are optional.
		asOfficer(post(transfers(this.a)).content("""
				{"itemDescription": "Network switch", "reason": "Replacement", "from": %s, "to": %s}
				""".formatted(here, there))).andExpect(status().isCreated())
			.andExpect(jsonPath("$.itemIdentifier").doesNotExist())
			.andExpect(jsonPath("$.accessories").doesNotExist());
	}

	// --- transfer numbers -------------------------------------------------------------------

	@Test
	void transferNumbersRunInOrderSeparatelyForEachInstitution() throws Exception {
		MockHttpSession adminOfB = this.b.administrator().session();
		String officeOfB = location(this.b, "HO", "B's office");

		asOfficer(post(transfers(this.a)).content(toHeadOffice("One")))
			.andExpect(jsonPath("$.transferNumber").value("TR-" + YEAR + "-0001"));
		asOfficer(post(transfers(this.a)).content(toHeadOffice("Two")))
			.andExpect(jsonPath("$.transferNumber").value("TR-" + YEAR + "-0002"));
		as(adminOfB, post(transfers(this.b)).content(transfer("B's first", at(officeOfB), outside("A shop"))))
			.andExpect(jsonPath("$.transferNumber").value("TR-" + YEAR + "-0001"));
		asOfficer(post(transfers(this.a)).content(toHeadOffice("Three")))
			.andExpect(jsonPath("$.transferNumber").value("TR-" + YEAR + "-0003"));
	}

	/** Several officers ask at the same instant: every transfer gets its own number, with none skipped. */
	@Test
	void transfersAskedForAtTheSameMomentNeverShareANumber() throws Exception {
		int requests = 10;
		List<JoinedMember> officers = List.of(this.officer, TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER"),
				TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER"));
		CountDownLatch start = new CountDownLatch(1);
		List<Future<String>> pending = new ArrayList<>();

		try (ExecutorService executor = Executors.newFixedThreadPool(requests)) {
			for (int i = 0; i < requests; i++) {
				MockHttpSession session = officers.get(i % officers.size()).session();
				String body = toHeadOffice("Simultaneous " + i);
				pending.add(executor.submit(() -> {
					start.await();
					String response = as(session, post(transfers(this.a)).content(body)).andExpect(status().isCreated())
						.andReturn()
						.getResponse()
						.getContentAsString();
					return JsonPath.<String>read(response, "$.transferNumber");
				}));
			}
			start.countDown();

			List<String> numbers = new ArrayList<>();
			for (Future<String> result : pending) {
				numbers.add(result.get());
			}
			List<String> expected = new ArrayList<>();
			for (int n = 1; n <= requests; n++) {
				expected.add("TR-%d-%04d".formatted(YEAR, n));
			}
			assertThat(numbers).containsExactlyInAnyOrderElementsOf(expected);
		}
	}

	// --- who may use transfers --------------------------------------------------------------

	@Test
	void onlyItStaffAndAdministratorsSeeAndLookAfterTransfers() throws Exception {
		JoinedMember staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember manager = TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER");
		String id = id(asOfficer(post(transfers(this.a)).content(toHeadOffice("A computer"))));
		String correction = toHeadOffice("Changed").replace("}\n", ", \"version\": 0}\n");

		for (MockHttpSession outsider : new MockHttpSession[] { staff.session(), manager.session() }) {
			as(outsider, get(transfers(this.a))).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("auth.forbidden"));
			as(outsider, get(transfers(this.a) + "/" + id)).andExpect(status().isForbidden());
			as(outsider, get(transfers(this.a) + "/" + id + "/history")).andExpect(status().isForbidden());
			as(outsider, post(transfers(this.a)).content(toHeadOffice("Planted"))).andExpect(status().isForbidden());
			as(outsider, put(transfers(this.a) + "/" + id).content(correction)).andExpect(status().isForbidden());
		}
		this.mockMvc.perform(get(transfers(this.a))).andExpect(status().isUnauthorized());
		// The platform administrator has no way into an institution's transfers either.
		as(TestSessions.signInAsAdmin(this.mockMvc), get(transfers(this.a))).andExpect(status().isForbidden());

		// The institution's administrator looks after transfers too.
		as(this.a.administrator().session(), post(transfers(this.a)).content(toHeadOffice("From the administrator")))
			.andExpect(status().isCreated());
		as(this.a.administrator().session(), get(transfers(this.a))).andExpect(jsonPath("$.content", hasSize(2)));
		asOfficer(get(transfers(this.a) + "/" + id)).andExpect(jsonPath("$.itemDescription").value("A computer"));
	}

	// --- finding transfers ------------------------------------------------------------------

	@Test
	void transfersCanBeSearchedFilteredAndSorted() throws Exception {
		String kandy = location(this.a, "KDY", "Kandy District Office");
		asOfficer(post(transfers(this.a)).content(toHeadOffice("Desktop computer, Dell OptiPlex 3080")));
		asOfficer(post(transfers(this.a)).content("""
				{"itemDescription": "Laser printer", "itemIdentifier": "SN-88-PRN-100%%", "reason": "Fuser unit failed.",
				 "from": %s, "to": %s}
				""".formatted(at(this.headOffice), outside("ABC Computers, Colombo 03"))));
		asOfficer(post(transfers(this.a)).content(transfer("Network switch", at(this.headOffice), at(kandy))));

		// Most recently requested first.
		asOfficer(get(transfers(this.a)))
			.andExpect(jsonPath("$.content[*].itemDescription",
					contains("Network switch", "Laser printer", "Desktop computer, Dell OptiPlex 3080")))
			.andExpect(jsonPath("$.page.totalElements").value(3));
		asOfficer(get(transfers(this.a)).param("status", "REQUESTED")).andExpect(jsonPath("$.content", hasSize(3)));
		// A location matches at either end of the journey.
		asOfficer(get(transfers(this.a)).param("locationId", this.polonnaruwa))
			.andExpect(jsonPath("$.content[*].itemDescription", contains("Desktop computer, Dell OptiPlex 3080")));
		asOfficer(get(transfers(this.a)).param("locationId", this.headOffice))
			.andExpect(jsonPath("$.content", hasSize(3)));
		asOfficer(get(transfers(this.a)).param("locationId", kandy))
			.andExpect(jsonPath("$.content[*].itemDescription", contains("Network switch")));
		asOfficer(get(transfers(this.a)).param("locationId", UUID.randomUUID().toString()))
			.andExpect(jsonPath("$.content", hasSize(0)));

		// Text is looked for in the number, the item, its serial number and outside places.
		asOfficer(get(transfers(this.a)).param("q", "OPTIPLEX")).andExpect(jsonPath("$.content", hasSize(1)));
		asOfficer(get(transfers(this.a)).param("q", "sn-88"))
			.andExpect(jsonPath("$.content[*].itemDescription", contains("Laser printer")));
		asOfficer(get(transfers(this.a)).param("q", "abc computers"))
			.andExpect(jsonPath("$.content[*].itemDescription", contains("Laser printer")));
		asOfficer(get(transfers(this.a)).param("q", "TR-" + YEAR + "-0003"))
			.andExpect(jsonPath("$.content[*].itemDescription", contains("Network switch")));
		asOfficer(get(transfers(this.a)).param("q", "100%")).andExpect(jsonPath("$.content", hasSize(1)));
		asOfficer(get(transfers(this.a)).param("q", "1_0%")).andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(transfers(this.a)).param("q", "printer").param("locationId", kandy))
			.andExpect(jsonPath("$.content", hasSize(0)));

		asOfficer(get(transfers(this.a)).param("sort", "transferNumber,asc"))
			.andExpect(jsonPath("$.content[0].itemDescription").value("Desktop computer, Dell OptiPlex 3080"));
		asOfficer(get(transfers(this.a)).param("size", "2").param("page", "1"))
			.andExpect(jsonPath("$.content[*].itemDescription", contains("Desktop computer, Dell OptiPlex 3080")));
		asOfficer(get(transfers(this.a)).param("sort", "reason")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
		asOfficer(get(transfers(this.a)).param("status", "TELEPORTED")).andExpect(status().isBadRequest());
		asOfficer(get(transfers(this.a) + "/" + UUID.randomUUID())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("transfer.not-found"));
	}

	// --- correcting a transfer --------------------------------------------------------------

	@Test
	void correctingATransferRecordsWhatChangedAndWhoChangedIt() throws Exception {
		String kandy = location(this.a, "KDY", "Kandy District Office");
		String id = id(asOfficer(post(transfers(this.a)).content(toHeadOffice("Desktop computer"))));
		String url = transfers(this.a) + "/" + id;
		String corrected = """
				{"itemDescription": "Desktop computer, Dell OptiPlex 3080", "itemIdentifier": "BOR/INV/2021/0465",
				 "accessories": "Power cable", "reason": "For inspection at Head Office.",
				 "from": %s, "to": %s, "version": %d}
				""";

		as(this.a.administrator().session(),
				put(url).content(corrected.formatted(at(kandy), outside("ABC Computers, Colombo 03"), 0)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.itemDescription").value("Desktop computer, Dell OptiPlex 3080"))
			.andExpect(jsonPath("$.from.name").value("Kandy District Office"))
			.andExpect(jsonPath("$.to.name").value("ABC Computers, Colombo 03"))
			.andExpect(jsonPath("$.to.outside").value(true))
			.andExpect(jsonPath("$.transferNumber").value("TR-" + YEAR + "-0001"))
			.andExpect(jsonPath("$.version").value(1))
			// Still shown as asked for by the officer who first recorded it.
			.andExpect(jsonPath("$.requestedBy.membershipId").value(this.officer.membershipId().toString()));

		String same = corrected.formatted(at(kandy), outside("ABC Computers, Colombo 03"), 1);
		// Someone still looking at the old version is told, and nothing is overwritten.
		asOfficer(put(url).content(corrected.formatted(at(this.headOffice), at(kandy), 0)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.stale-version"));
		// Sending the same details again changes nothing and records nothing.
		asOfficer(put(url).content(same)).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
		// A correction that breaks the rules is refused and leaves the transfer alone.
		asOfficer(put(url).content(corrected.formatted(at(kandy), at(kandy), 1))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("transfer.same-place"));
		asOfficer(put(url).content(corrected.formatted(at(UUID.randomUUID().toString()), at(kandy), 1)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("location.not-found"));
		asOfficer(put(url).content(toHeadOffice("No version"))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));

		asOfficer(get(url)).andExpect(jsonPath("$.from.locationId").value(kandy))
			.andExpect(jsonPath("$.version").value(1));
		asOfficer(get(url + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("REQUESTED", "DETAILS_CHANGED")))
			.andExpect(jsonPath("$.content[1].note")
				.value("Item: Desktop computer → Desktop computer, Dell OptiPlex 3080;"
						+ " Serial or inventory number: BOR/INV/2021/0456 → BOR/INV/2021/0465;"
						+ " From: Polonnaruwa Rehabilitation Centre → Kandy District Office;"
						+ " To: Head Office → ABC Computers, Colombo 03"))
			.andExpect(jsonPath("$.content[1].actor.displayName").value("Invited Person"))
			.andExpect(jsonPath("$.page.totalElements").value(2));
		asOfficer(get(url + "/history").param("sort", "occurredAt,desc"))
			.andExpect(jsonPath("$.content[*].type", contains("DETAILS_CHANGED", "REQUESTED")));
		asOfficer(get(url + "/history").param("sort", "note")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
	}

	/** A location closed after the transfer was asked for may stay on it, but cannot be newly chosen. */
	@Test
	void aLocationThatHasGoneOutOfUseStaysOnATransferButCannotBeChosenAnew() throws Exception {
		String closing = location(this.a, "TMP", "Temporary store");
		String id = id(asOfficer(post(transfers(this.a)).content(transfer("Monitor", at(closing), at(this.headOffice)))));
		String url = transfers(this.a) + "/" + id;
		as(this.a.administrator().session(), post(base(this.a) + "/locations/" + closing + "/deactivate"))
			.andExpect(status().isOk());
		String body = """
				{"itemDescription": "%s", "reason": "For inspection at Head Office.", "from": %s, "to": %s,
				 "version": %d}
				""";

		asOfficer(put(url).content(body.formatted("Monitor, 24 inch", at(closing), at(this.headOffice), 0)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.from.name").value("Temporary store"));
		asOfficer(put(url).content(body.formatted("Monitor, 24 inch", at(this.polonnaruwa), at(closing), 1)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("location.inactive"));
		asOfficer(get(url)).andExpect(jsonPath("$.from.locationId").value(closing));
	}

	// --- institutions stay apart ------------------------------------------------------------

	@Test
	void anotherInstitutionsTransfersAndLocationsAreOutOfReach() throws Exception {
		String transferOfA = id(asOfficer(post(transfers(this.a)).content(toHeadOffice("A's computer"))));
		MockHttpSession adminOfB = this.b.administrator().session();
		String officeOfB = location(this.b, "HO", "B's office");
		String change = transfer("Taken over", at(officeOfB), outside("Somewhere")).replace("}\n",
				", \"version\": 0}\n");

		as(adminOfB, get(transfers(this.b))).andExpect(jsonPath("$.content", hasSize(0)));
		// Through their own institution's address: the transfer is not theirs to find.
		as(adminOfB, get(transfers(this.b) + "/" + transferOfA)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("transfer.not-found"));
		as(adminOfB, get(transfers(this.b) + "/" + transferOfA + "/history")).andExpect(status().isNotFound());
		as(adminOfB, put(transfers(this.b) + "/" + transferOfA).content(change)).andExpect(status().isNotFound());
		// Through A's address: B's administrator is nobody there.
		as(adminOfB, get(transfers(this.a))).andExpect(status().isNotFound());
		as(adminOfB, get(transfers(this.a) + "/" + transferOfA)).andExpect(status().isNotFound());
		as(adminOfB, post(transfers(this.a)).content(toHeadOffice("Planted"))).andExpect(status().isNotFound());
		// B cannot send anything to or from one of A's locations.
		as(adminOfB, post(transfers(this.b)).content(transfer("B's printer", at(officeOfB), at(this.headOffice))))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("location.not-found"));
		as(adminOfB, get(transfers(this.b)).param("locationId", this.headOffice))
			.andExpect(jsonPath("$.content", hasSize(0)));

		asOfficer(get(transfers(this.a))).andExpect(jsonPath("$.content[*].itemDescription", contains("A's computer")));
		asOfficer(get(transfers(this.a) + "/" + transferOfA)).andExpect(jsonPath("$.version").value(0));
	}

	/** The database itself keeps transfers, their histories and their numbering apart. */
	@Test
	void theDatabaseKeepsTransfersApartForPlainSql() throws Exception {
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		String officeOfB = location(this.b, "HO", "B's office");
		String transferOfA = id(asOfficer(post(transfers(this.a)).content(toHeadOffice("A's computer"))));
		as(officerOfB.session(), post(transfers(this.b)).content(transfer("B's printer", at(officeOfB), outside("A shop"))))
			.andExpect(status().isCreated());
		UUID admin = TestData.adminId(this.jdbcTemplate);

		List<String> itemsSeenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForList("SELECT item_description FROM equipment_transfer", String.class));
		Long historySeenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(), () -> this.jdbcTemplate
			.queryForObject("SELECT count(*) FROM equipment_transfer_activity", Long.class));
		Long countersSeenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM equipment_transfer_number", Long.class));
		Integer changedByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.update("UPDATE equipment_transfer SET item_description = 'Taken over'"));
		Long seenByNobody = this.transactionTemplate.execute(
				(status) -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM equipment_transfer", Long.class));

		assertThat(itemsSeenByB).containsExactly("B's printer");
		assertThat(historySeenByB).isEqualTo(1);
		assertThat(countersSeenByB).isEqualTo(1);
		assertThat(changedByB).isEqualTo(1);
		assertThat(seenByNobody).isZero();
		asOfficer(get(transfers(this.a) + "/" + transferOfA))
			.andExpect(jsonPath("$.itemDescription").value("A's computer"));
		// A transfer of B's cannot point at one of A's locations, even with plain SQL.
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.b.id(),
					() -> this.jdbcTemplate.update("""
							INSERT INTO equipment_transfer (institution_id, transfer_number, status, item_description,
							                                reason, from_location_id, to_place, requested_by,
							                                created_by, updated_by)
							VALUES (?, 'TR-2026-9999', 'REQUESTED', 'Planted', 'None', ?, 'Elsewhere', ?, ?, ?)
							""", this.b.id(), UUID.fromString(this.headOffice), officerOfB.membershipId(), admin,
							admin)))
			.rootCause()
			.hasMessageContaining("fk_equipment_transfer_from_location");
	}

	/** A transfer's history can be added to but never rewritten or erased, and no transfer can be deleted. */
	@Test
	void transfersAndTheirHistoryCannotBeErased() throws Exception {
		id(asOfficer(post(transfers(this.a)).content(toHeadOffice("A computer with a history"))));

		for (String attempt : new String[] { "UPDATE equipment_transfer_activity SET note = 'rewritten'",
				"DELETE FROM equipment_transfer_activity", "DELETE FROM equipment_transfer",
				"DELETE FROM equipment_transfer_number" }) {
			Assertions
				.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
						() -> this.jdbcTemplate.update(attempt)))
				.as(attempt)
				.rootCause()
				.hasMessageContaining("permission denied");
		}
	}

	/** The rules about transfers hold even for SQL that skips the application. */
	@Test
	void theDatabaseHoldsTheRulesAboutTransfersItself() throws Exception {
		UUID transfer = UUID.fromString(id(asOfficer(post(transfers(this.a)).content(toHeadOffice("A computer")))));
		UUID headOfficeId = UUID.fromString(this.headOffice);

		refused("UPDATE equipment_transfer SET status = 'TELEPORTED' WHERE id = ?", "ck_equipment_transfer_status",
				transfer);
		refused("UPDATE equipment_transfer SET item_description = '  ' WHERE id = ?", "ck_equipment_transfer_item",
				transfer);
		refused("UPDATE equipment_transfer SET reason = ' ' WHERE id = ?", "ck_equipment_transfer_reason", transfer);
		// An end named both ways, or not at all.
		refused("UPDATE equipment_transfer SET from_place = 'Polonnaruwa' WHERE id = ?", "ck_equipment_transfer_from",
				transfer);
		refused("UPDATE equipment_transfer SET to_location_id = NULL WHERE id = ?", "ck_equipment_transfer_to",
				transfer);
		// Both ends outside, and both ends the same.
		refused("""
				UPDATE equipment_transfer
				   SET from_location_id = NULL, from_place = 'Shop A', to_location_id = NULL, to_place = 'Shop B'
				 WHERE id = ?
				""", "ck_equipment_transfer_own_end", transfer);
		refused("UPDATE equipment_transfer SET from_location_id = ? WHERE id = ?", "ck_equipment_transfer_route",
				headOfficeId, transfer);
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
