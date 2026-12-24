package com.civicdesk.procurement;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.Institution;
import com.civicdesk.TestInstitutions.JoinedMember;
import com.civicdesk.TestScans;
import com.civicdesk.TestSessions;
import com.civicdesk.shared.storage.DocumentStorage;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import static com.civicdesk.TestCsrf.csrf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The quotations of procurement requests end to end: the application, its real database and a
 * real file storage. Covers adding, correcting and withdrawing what suppliers offered, which
 * one is the cheapest, recommending one, their scanned copies, who may do what, and that one
 * institution's quotations and files stay out of every other institution's reach.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class ProcurementQuotationIT {

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Colombo"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private DocumentStorage storage;

	private Institution a;

	private Institution b;

	private String itDivision;

	private JoinedMember officer;

	@BeforeEach
	void twoInstitutionsADepartmentAndAnItOfficer() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.itDivision = department(this.a, "IT", "IT Division");
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
	}

	private static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	private String requests() {
		return base(this.a) + "/procurement-requests";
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

	private static String idOf(String url) {
		return url.substring(url.lastIndexOf('/') + 1);
	}

	private String department(Institution institution, String code, String name) throws Exception {
		return id(asAdminOf(institution, post(base(institution) + "/departments")
			.content("{\"code\": \"%s\", \"name\": \"%s\"}".formatted(code, name))));
	}

	private JoinedMember join(String name, String role, String departmentId) throws Exception {
		String email = TestInstitutions.uniqueEmail();
		String invited = asAdminOf(this.a, post(base(this.a) + "/members/invitations").content("""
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

	/** A draft by the IT officer for the IT division with one item, as a URL. */
	private String drafted(String title) throws Exception {
		return requests() + "/" + id(asOfficer(post(requests()).content("""
				{"kind": "EQUIPMENT", "title": "%s", "justification": "The old one failed.", "departmentId": "%s",
				 "items": [{"description": "Power supply PWR-C2-640WAC", "quantity": 1, "estimatedUnitPrice": 12500}]}
				""".formatted(title, this.itDivision))));
	}

	private static String offer(String supplier, String amount, String extra) {
		return "{\"supplier\": \"%s\", \"quotedOn\": \"%s\", \"amount\": %s%s}".formatted(supplier,
				TODAY.minusDays(2), amount, (extra != null) ? ", " + extra : "");
	}

	/** Adds a quotation to the request and answers its URL. */
	private String quoted(String request, String supplier, String amount) throws Exception {
		return request + "/quotations/"
				+ id(asOfficer(post(request + "/quotations").content(offer(supplier, amount, null))));
	}

	private ResultActions move(String url, String status, String note) throws Exception {
		return asOfficer(post(url + "/status").content("{\"status\": \"%s\"%s}".formatted(status,
				(note != null) ? ", \"note\": \"" + note + "\"" : "")));
	}

	/** Uploads the way a browser does: a form with one part named "file". */
	private ResultActions upload(MockHttpSession session, String quotation, String name, byte[] content)
			throws Exception {
		return this.mockMvc
			.perform(multipart(quotation + "/files").file(new MockMultipartFile("file", name, "application/pdf", content))
				.session(session)
				.with(csrf()));
	}

	private ResultActions upload(String quotation, String name, byte[] content) throws Exception {
		return upload(this.officer.session(), quotation, name, content);
	}

	/** A small PDF that differs from every other one made here. */
	private static byte[] pdf(String text) {
		return ("%PDF-1.7\n% " + text + " " + UUID.randomUUID() + "\n%%EOF\n").getBytes(StandardCharsets.UTF_8);
	}

	// --- adding and comparing ---------------------------------------------------------------

	@Test
	void quotationsAreAddedListedAndComparedByPrice() throws Exception {
		String request = drafted("Replacement power supply");

		ResultActions added = asOfficer(post(request + "/quotations").content("""
				{"supplier": "  Lanka Computers  ", "supplierReference": " Q-118 ", "quotedOn": "%s", "amount": 12500,
				 "validUntil": "%s", "note": "Includes delivery."}
				""".formatted(TODAY.minusDays(2), TODAY.plusDays(28))));
		String dear = id(added);
		added.andExpect(header().string("Location", endsWith("/quotations")))
			.andExpect(jsonPath("$.supplier").value("Lanka Computers"))
			.andExpect(jsonPath("$.supplierReference").value("Q-118"))
			.andExpect(jsonPath("$.quotedOn").value(TODAY.minusDays(2).toString()))
			.andExpect(jsonPath("$.amount").value(12500.00))
			.andExpect(jsonPath("$.validUntil").value(TODAY.plusDays(28).toString()))
			.andExpect(jsonPath("$.expired").value(false))
			.andExpect(jsonPath("$.note").value("Includes delivery."))
			// The only one is the cheapest.
			.andExpect(jsonPath("$.cheapest").value(true))
			.andExpect(jsonPath("$.recommended").value(false))
			.andExpect(jsonPath("$.recommendationReason").doesNotExist())
			.andExpect(jsonPath("$.fileCount").value(0))
			.andExpect(jsonPath("$.addedBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.withdrawn").value(false))
			.andExpect(jsonPath("$.version").value(0));
		String cheap = idOf(quoted(request, "Metro IT", "11900.50"));
		// An offer whose day has passed is still listed, and says so.
		String lapsed = id(asOfficer(post(request + "/quotations").content(
				offer("Kandy Systems", "11900.5", "\"validUntil\": \"" + TODAY.minusDays(1) + "\""))));

		asOfficer(get(request + "/quotations")).andExpect(status().isOk())
			.andExpect(jsonPath("$[*].id", contains(dear, cheap, lapsed)))
			// Equal offers are both the cheapest.
			.andExpect(jsonPath("$[*].cheapest", contains(false, true, true)))
			.andExpect(jsonPath("$[*].expired", contains(false, false, true)));
		asOfficer(get(request)).andExpect(jsonPath("$.quotationCount").value(3))
			.andExpect(jsonPath("$.recommendation").doesNotExist())
			// Quotations are not part of what the request itself says.
			.andExpect(jsonPath("$.version").value(0));
		asOfficer(get(request + "/timeline"))
			.andExpect(jsonPath("$.content[*].type",
					contains("RECORDED", "QUOTATION_ADDED", "QUOTATION_ADDED", "QUOTATION_ADDED")))
			.andExpect(jsonPath("$.content[1].note").value("Lanka Computers, Rs 12,500.00 (ref Q-118)"))
			.andExpect(jsonPath("$.content[2].note").value("Metro IT, Rs 11,900.50"));

		// They can still be added after the request is handed in.
		move(request, "SUBMITTED", null).andExpect(status().isOk());
		asOfficer(post(request + "/quotations").content(offer("Colombo Networks", "13000", null)))
			.andExpect(status().isCreated());
	}

	@Test
	void aQuotationSaysWhoOfferedWhenAndForHowMuch() throws Exception {
		String request = drafted("Replacement power supply");

		for (String body : new String[] { "{\"quotedOn\": \"" + TODAY + "\", \"amount\": 100}",
				"{\"supplier\": \" \", \"quotedOn\": \"" + TODAY + "\", \"amount\": 100}",
				"{\"supplier\": \"Lanka Computers\", \"amount\": 100}",
				"{\"supplier\": \"Lanka Computers\", \"quotedOn\": \"" + TODAY + "\"}", offer("Lanka Computers", "0", null),
				offer("Lanka Computers", "-5", null), offer("Lanka Computers", "10.555", null) }) {
			asOfficer(post(request + "/quotations").content(body)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("validation.failed"));
		}
		asOfficer(post(request + "/quotations").content("""
				{"supplier": "Lanka Computers", "quotedOn": "%s", "amount": 100}""".formatted(TODAY.plusDays(1))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.quotation-date-in-future"));
		asOfficer(post(request + "/quotations").content(
				offer("Lanka Computers", "100", "\"validUntil\": \"" + TODAY.minusDays(3) + "\"")))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.quotation-validity-before-date"));
		asOfficer(post(requests() + "/" + UUID.randomUUID() + "/quotations").content(offer("Lanka Computers", "100", null)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("procurement.not-found"));
		asOfficer(get(request + "/quotations")).andExpect(jsonPath("$", hasSize(0)));
	}

	// --- correcting and withdrawing ---------------------------------------------------------

	@Test
	void aQuotationIsCorrectedAndOneAddedByMistakeIsWithdrawn() throws Exception {
		String request = drafted("Replacement power supply");
		String other = drafted("Rack fan");
		String quotation = quoted(request, "Lanka Computers", "12500");
		String cheaper = quoted(request, "Metro IT", "11900");

		asOfficer(put(quotation).content(offer("Lanka Computers (Pvt) Ltd", "11500", "\"version\": 0")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.supplier").value("Lanka Computers (Pvt) Ltd"))
			.andExpect(jsonPath("$.amount").value(11500.00))
			// Now it undercuts the other one.
			.andExpect(jsonPath("$.cheapest").value(true))
			.andExpect(jsonPath("$.version").value(1));
		// The same again changes nothing and records nothing.
		asOfficer(put(quotation).content(offer("Lanka Computers (Pvt) Ltd", "11500.00", "\"version\": 1")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(1));
		asOfficer(put(quotation).content(offer("Lanka Computers", "11000", "\"version\": 0")))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.quotation-stale-version"));
		asOfficer(put(quotation).content(offer("Lanka Computers", "11000", null))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		// A quotation is reached through its own request only.
		asOfficer(put(other + "/quotations/" + idOf(quotation)).content(offer("x", "1", "\"version\": 1")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("procurement.quotation-not-found"));

		asOfficer(post(cheaper + "/withdraw").content("{}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(post(cheaper + "/withdraw").content("{\"reason\": \"It was for another request.\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.withdrawn").value(true))
			.andExpect(jsonPath("$.withdrawnReason").value("It was for another request."))
			.andExpect(jsonPath("$.withdrawnBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.cheapest").value(false));
		// It stays listed, but no longer counts and cannot be touched.
		asOfficer(get(request + "/quotations")).andExpect(jsonPath("$[*].withdrawn", contains(false, true)))
			.andExpect(jsonPath("$[*].cheapest", contains(true, false)));
		asOfficer(get(request)).andExpect(jsonPath("$.quotationCount").value(1));
		for (ResultActions refused : new ResultActions[] {
				asOfficer(put(cheaper).content(offer("Metro IT", "1", "\"version\": 1"))),
				asOfficer(post(cheaper + "/withdraw").content("{\"reason\": \"Again\"}")),
				asOfficer(put(cheaper + "/recommendation").content("{}")),
				upload(cheaper, "quotation.pdf", pdf("for a withdrawn quotation")) }) {
			refused.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("procurement.quotation-withdrawn"));
		}

		asOfficer(get(request + "/timeline"))
			.andExpect(jsonPath("$.content[*].type", contains("RECORDED", "QUOTATION_ADDED", "QUOTATION_ADDED",
					"QUOTATION_CHANGED", "QUOTATION_WITHDRAWN")))
			.andExpect(jsonPath("$.content[3].note").value("Lanka Computers. Supplier: Lanka Computers →"
					+ " Lanka Computers (Pvt) Ltd; Amount: Rs 12,500.00 → Rs 11,500.00"))
			.andExpect(jsonPath("$.content[4].note").value("Metro IT, Rs 11,900.00. It was for another request."));
	}

	// --- recommending -----------------------------------------------------------------------

	@Test
	void oneQuotationIsRecommendedAndOneThatIsNotTheCheapestNeedsAReason() throws Exception {
		String request = drafted("Replacement power supply");
		String dear = quoted(request, "Lanka Computers", "12500");
		String cheap = quoted(request, "Metro IT", "11900");

		asOfficer(put(cheap + "/recommendation").content("{}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.recommended").value(true))
			.andExpect(jsonPath("$.recommendationReason").doesNotExist());
		asOfficer(get(request)).andExpect(jsonPath("$.recommendation.quotationId").value(idOf(cheap)))
			.andExpect(jsonPath("$.recommendation.supplier").value("Metro IT"))
			.andExpect(jsonPath("$.recommendation.amount").value(11900.00))
			.andExpect(jsonPath("$.recommendation.cheapest").value(true));

		asOfficer(put(dear + "/recommendation").content("{\"reason\": \" \"}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.recommendation-reason-required"));
		// Refused, so the other one is still the one to go with.
		asOfficer(get(request)).andExpect(jsonPath("$.recommendation.quotationId").value(idOf(cheap)));

		String why = "{\"reason\": \"Delivers within a week; the other needs two months.\"}";
		asOfficer(put(dear + "/recommendation").content(why)).andExpect(status().isOk())
			.andExpect(jsonPath("$.recommended").value(true))
			.andExpect(jsonPath("$.recommendationReason").value("Delivers within a week; the other needs two months."))
			.andExpect(jsonPath("$.cheapest").value(false));
		// A request recommends one quotation at a time.
		asOfficer(get(request + "/quotations")).andExpect(jsonPath("$[*].recommended", contains(true, false)));
		asOfficer(get(request)).andExpect(jsonPath("$.recommendation.quotationId").value(idOf(dear)))
			.andExpect(jsonPath("$.recommendation.cheapest").value(false));
		// The same again changes nothing and records nothing.
		asOfficer(put(dear + "/recommendation").content(why)).andExpect(status().isOk());

		asOfficer(delete(cheap + "/recommendation")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("procurement.quotation-not-recommended"));
		asOfficer(delete(dear + "/recommendation")).andExpect(status().isOk())
			.andExpect(jsonPath("$.recommended").value(false))
			.andExpect(jsonPath("$.recommendationReason").doesNotExist());
		asOfficer(get(request)).andExpect(jsonPath("$.recommendation").doesNotExist());

		// Withdrawing the recommended one leaves the request recommending none.
		asOfficer(put(cheap + "/recommendation").content("{}")).andExpect(status().isOk());
		asOfficer(post(cheap + "/withdraw").content("{\"reason\": \"The supplier took it back.\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.recommended").value(false));
		asOfficer(get(request)).andExpect(jsonPath("$.recommendation").doesNotExist());

		asOfficer(get(request + "/timeline?size=20"))
			.andExpect(jsonPath("$.content[*].type",
					contains("RECORDED", "QUOTATION_ADDED", "QUOTATION_ADDED", "QUOTATION_RECOMMENDED",
							"QUOTATION_RECOMMENDED", "RECOMMENDATION_REMOVED", "QUOTATION_RECOMMENDED",
							"QUOTATION_WITHDRAWN")))
			.andExpect(jsonPath("$.content[3].note").value("Metro IT, Rs 11,900.00 (the cheapest)"))
			.andExpect(jsonPath("$.content[4].note").value(
					"Lanka Computers, Rs 12,500.00. Delivers within a week; the other needs two months."))
			.andExpect(jsonPath("$.content[5].note").value("Lanka Computers, Rs 12,500.00"))
			.andExpect(jsonPath("$.content[7].note")
				.value("Metro IT, Rs 11,900.00. The supplier took it back. It was the recommended quotation."));
	}

	@Test
	void aCheaperQuotationThatArrivesLaterMustBeAnsweredBeforeHandingIn() throws Exception {
		String request = drafted("Replacement power supply");
		String first = quoted(request, "Lanka Computers", "12500");
		// The only quotation is the cheapest, so no reason is asked for.
		asOfficer(put(first + "/recommendation").content("{}")).andExpect(status().isOk());

		quoted(request, "Metro IT", "11900");
		asOfficer(get(request)).andExpect(jsonPath("$.recommendation.quotationId").value(idOf(first)))
			.andExpect(jsonPath("$.recommendation.cheapest").value(false))
			.andExpect(jsonPath("$.recommendation.reason").doesNotExist());
		move(request, "SUBMITTED", null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.recommendation-unexplained"));
		asOfficer(get(request)).andExpect(jsonPath("$.status").value("DRAFT"))
			.andExpect(jsonPath("$.submittedAt").doesNotExist());

		asOfficer(put(first + "/recommendation").content("{\"reason\": \"They hold the part in stock.\"}"))
			.andExpect(status().isOk());
		move(request, "SUBMITTED", null).andExpect(status().isOk())
			.andExpect(jsonPath("$.recommendation.reason").value("They hold the part in stock."));
	}

	// --- scanned copies ---------------------------------------------------------------------

	@Test
	void theScannedCopyOfAQuotationIsAttachedDownloadedAndWithdrawn() throws Exception {
		String request = drafted("Replacement power supply");
		String quotation = quoted(request, "Lanka Computers", "12500");
		byte[] scan = pdf("the quotation");

		ResultActions attached = upload(quotation, "Q-118 Lanka.pdf", scan);
		String fileId = id(attached);
		attached.andExpect(header().string("Location", endsWith("/files/" + fileId + "/content")))
			.andExpect(jsonPath("$.fileName").value("Q-118 Lanka.pdf"))
			.andExpect(jsonPath("$.contentType").value("application/pdf"))
			.andExpect(jsonPath("$.sizeBytes").value(scan.length))
			.andExpect(jsonPath("$.uploadedBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.withdrawn").value(false))
			// Where it is kept is nobody's business.
			.andExpect(content().string(not(containsString("institutions/"))));
		String file = quotation + "/files/" + fileId;

		asOfficer(get(file + "/content")).andExpect(status().isOk())
			.andExpect(content().bytes(scan))
			.andExpect(content().contentType(MediaType.APPLICATION_PDF))
			.andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, scan.length))
			.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")));
		asOfficer(get(quotation + "/files")).andExpect(jsonPath("$[*].id", contains(fileId)));
		asOfficer(get(request + "/quotations")).andExpect(jsonPath("$[0].fileCount").value(1));

		// The same scan twice, and what is not a scan at all.
		upload(quotation, "again.pdf", scan).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.file-already-attached"));
		upload(quotation, "notes.pdf", "Just some text".getBytes(StandardCharsets.UTF_8))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("file.type-not-allowed"));
		upload(quotation, "photo.jpg", TestScans.JPEG).andExpect(status().isCreated())
			.andExpect(jsonPath("$.contentType").value("image/jpeg"));
		// It is kept under its own institution, apart from everyone else's.
		String key = TestData.inInstitution(this.transactionTemplate, this.a.id(),
				() -> this.jdbcTemplate.queryForObject(
						"SELECT storage_key FROM procurement_quotation_file WHERE id = ?", String.class,
						UUID.fromString(fileId)));
		Assertions.assertThat(key)
			.startsWith("institutions/" + this.a.id() + "/procurement/" + idOf(request) + "/quotations/"
					+ idOf(quotation) + "/");
		try (var stored = this.storage.open(key)) {
			Assertions.assertThat(stored.readAllBytes()).isEqualTo(scan);
		}

		asOfficer(post(file + "/withdraw").content("{}")).andExpect(status().isBadRequest());
		asOfficer(post(file + "/withdraw").content("{\"reason\": \"The wrong supplier's quotation.\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.withdrawn").value(true))
			.andExpect(jsonPath("$.withdrawnReason").value("The wrong supplier's quotation."));
		asOfficer(get(file + "/content")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.file-withdrawn"));
		asOfficer(get(quotation + "/files")).andExpect(jsonPath("$[*].withdrawn", contains(true, false)));
		asOfficer(get(request + "/quotations")).andExpect(jsonPath("$[0].fileCount").value(1));
		// Withdrawn, the same scan can be attached again.
		upload(quotation, "Q-118 Lanka.pdf", scan).andExpect(status().isCreated());
		asOfficer(get(quotation + "/files/" + UUID.randomUUID() + "/content")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("procurement.file-not-found"));

		asOfficer(get(request + "/timeline"))
			.andExpect(jsonPath("$.content[*].type",
					contains("RECORDED", "QUOTATION_ADDED", "FILE_ADDED", "FILE_ADDED", "FILE_WITHDRAWN", "FILE_ADDED")))
			.andExpect(jsonPath("$.content[2].note", matchesPattern("Lanka Computers: Q-118 Lanka\\.pdf \\(PDF, .*\\)")))
			.andExpect(jsonPath("$.content[4].note")
				.value("Lanka Computers: Q-118 Lanka.pdf: The wrong supplier's quotation."));
	}

	@Test
	void aQuotationHoldsAFewFilesAndNoneOnceTheRequestIsCancelled() throws Exception {
		String request = drafted("Replacement power supply");
		String quotation = quoted(request, "Lanka Computers", "12500");

		for (int page = 1; page <= ProcurementQuotationFile.MAX_PER_QUOTATION; page++) {
			upload(quotation, "page " + page + ".pdf", pdf("page " + page)).andExpect(status().isCreated());
		}
		upload(quotation, "one too many.pdf", pdf("one too many")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.too-many-files"));

		String fileId = JsonPath.read(
				asOfficer(get(quotation + "/files")).andReturn().getResponse().getContentAsString(), "$[0].id");
		move(request, "CANCELLED", "No budget").andExpect(status().isOk());
		// A cancelled request is a record: it can be read, files and all, but not added to.
		asOfficer(get(quotation + "/files/" + fileId + "/content")).andExpect(status().isOk());
		asOfficer(post(quotation + "/files/" + fileId + "/withdraw").content("{\"reason\": \"Tidying up\"}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.cancelled"));
		asOfficer(put(quotation + "/recommendation").content("{}")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.cancelled"));
		asOfficer(post(quotation + "/withdraw").content("{\"reason\": \"Tidying up\"}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.cancelled"));
	}

	// --- who may do what --------------------------------------------------------------------

	@Test
	void whoeverSeesARequestReadsItsQuotationsAndFilesButOnlyThoseWhoWorkOnItChangeThem() throws Exception {
		JoinedMember manager = join("Chandra Bandara", "DEPARTMENT_MANAGER", this.itDivision);
		JoinedMember elsewhere = join("Ruwan Perera", "DEPARTMENT_MANAGER", department(this.a, "FIN", "Finance"));
		JoinedMember staff = join("Sunil Fernando", "STAFF", this.itDivision);
		String request = drafted("Replacement power supply");
		String quotation = quoted(request, "Lanka Computers", "12500");
		byte[] scan = pdf("the quotation");
		String file = quotation + "/files/" + id(upload(quotation, "quotation.pdf", scan));

		// The manager of the department it is for reads everything, and changes nothing.
		as(manager.session(), get(request + "/quotations")).andExpect(jsonPath("$", hasSize(1)));
		as(manager.session(), get(quotation + "/files")).andExpect(jsonPath("$", hasSize(1)));
		as(manager.session(), get(file + "/content")).andExpect(status().isOk()).andExpect(content().bytes(scan));
		for (ResultActions refused : new ResultActions[] {
				as(manager.session(), put(quotation).content(offer("Lanka Computers", "1", "\"version\": 0"))),
				as(manager.session(), post(quotation + "/withdraw").content("{\"reason\": \"Mine now\"}")),
				as(manager.session(), put(quotation + "/recommendation").content("{}")),
				as(manager.session(), delete(quotation + "/recommendation")),
				upload(manager.session(), quotation, "another.pdf", pdf("another")),
				as(manager.session(), post(file + "/withdraw").content("{\"reason\": \"Mine now\"}")) }) {
			refused.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("procurement.change-not-allowed"));
		}
		// On their own request they do all of it.
		String own = requests() + "/" + id(as(manager.session(), post(requests()).content("""
				{"kind": "EQUIPMENT", "title": "Laptop", "justification": "For the new officer."}""")));
		String ownQuotation = own + "/quotations/"
				+ id(as(manager.session(), post(own + "/quotations").content(offer("Metro IT", "250000", null))));
		upload(manager.session(), ownQuotation, "laptop.pdf", pdf("laptop")).andExpect(status().isCreated());
		as(manager.session(), put(ownQuotation + "/recommendation").content("{}")).andExpect(status().isOk());

		// To a manager of another department, the request and everything on it does not exist.
		for (String hidden : new String[] { request + "/quotations", quotation + "/files", file + "/content" }) {
			as(elsewhere.session(), get(hidden)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("procurement.not-found"));
		}
		upload(elsewhere.session(), quotation, "another.pdf", pdf("another")).andExpect(status().isNotFound());
		as(staff.session(), get(request + "/quotations")).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.forbidden"));
		as(staff.session(), get(file + "/content")).andExpect(status().isForbidden());
		upload(staff.session(), quotation, "another.pdf", pdf("another")).andExpect(status().isForbidden());

		// Another institution reaches none of it, by either way in.
		MockHttpSession adminOfB = this.b.administrator().session();
		String throughB = base(this.b) + "/procurement-requests/" + idOf(request) + "/quotations";
		as(adminOfB, get(throughB)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("procurement.not-found"));
		as(adminOfB, get(throughB + "/" + idOf(quotation) + "/files/" + idOf(file) + "/content"))
			.andExpect(status().isNotFound());
		as(adminOfB, get(file + "/content")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		this.mockMvc.perform(get(file + "/content")).andExpect(status().isUnauthorized());
		// Nothing of ours changed.
		asOfficer(get(quotation + "/files")).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].withdrawn").value(false));
	}

	// --- the database -----------------------------------------------------------------------

	@Test
	void theDatabaseHoldsTheRulesOfQuotationsAndFilesItself() throws Exception {
		String request = drafted("Replacement power supply");
		String recommended = quoted(request, "Metro IT", "11900");
		asOfficer(put(recommended + "/recommendation").content("{}")).andExpect(status().isOk());
		UUID first = UUID.fromString(idOf(recommended));
		UUID second = UUID.fromString(idOf(quoted(request, "Lanka Computers", "12500")));
		UUID fileId = UUID.fromString(id(upload(recommended, "quotation.pdf", pdf("the quotation"))));
		UUID admin = TestData.adminId(this.jdbcTemplate);
		UUID me = this.officer.membershipId();

		// A request recommends one quotation, only the recommended one says why, and a withdrawn
		// one is not recommended.
		refusedIn(this.a, "UPDATE procurement_quotation SET recommended = true WHERE id = ?",
				"uq_procurement_quotation_recommended", second);
		refusedIn(this.a, "UPDATE procurement_quotation SET recommended_reason = 'Because' WHERE id = ?",
				"ck_procurement_quotation_recommended", second);
		refusedIn(this.a,
				"UPDATE procurement_quotation SET withdrawn_at = now(), withdrawn_by = ?, withdrawn_reason = 'Mistake' WHERE id = ?",
				"ck_procurement_quotation_recommended", me, first);
		refusedIn(this.a, "UPDATE procurement_quotation SET withdrawn_at = now() WHERE id = ?",
				"ck_procurement_quotation_withdrawn", second);
		refusedIn(this.a, "UPDATE procurement_quotation SET amount = 0 WHERE id = ?",
				"ck_procurement_quotation_amount", second);
		refusedIn(this.a, "UPDATE procurement_quotation SET supplier = ' ' WHERE id = ?",
				"ck_procurement_quotation_supplier", second);
		refusedIn(this.a, "UPDATE procurement_quotation SET valid_until = quoted_on - 1 WHERE id = ?",
				"ck_procurement_quotation_valid_until", second);
		refusedIn(this.b,
				"INSERT INTO procurement_quotation (institution_id, request_id, supplier, quoted_on, amount, added_by,"
						+ " created_by, updated_by) VALUES (?, ?, 'Intruder', current_date, 1, ?, ?, ?)",
				"row-level security", this.a.id(), UUID.fromString(idOf(request)), me, admin, admin);
		Assertions
			.assertThat(TestData.inInstitution(this.transactionTemplate, this.b.id(),
					() -> this.jdbcTemplate.queryForObject(
							"SELECT (SELECT count(*) FROM procurement_quotation) + (SELECT count(*) FROM procurement_quotation_file)",
							Integer.class)))
			.isZero();

		refusedIn(this.a, "UPDATE procurement_quotation_file SET content_type = 'text/html' WHERE id = ?",
				"ck_procurement_quotation_file_content_type", fileId);
		refusedIn(this.a, "UPDATE procurement_quotation_file SET size_bytes = 0 WHERE id = ?",
				"ck_procurement_quotation_file_size", fileId);
		refusedIn(this.a, "UPDATE procurement_quotation_file SET withdrawn_reason = 'Half said' WHERE id = ?",
				"ck_procurement_quotation_file_withdrawn", fileId);
		refusedIn(this.a,
				"INSERT INTO procurement_quotation_file (institution_id, quotation_id, file_name, content_type, size_bytes,"
						+ " sha256, storage_key, uploaded_by, created_by, updated_by)"
						+ " SELECT institution_id, quotation_id, 'copy.pdf', content_type, size_bytes, sha256, 'elsewhere',"
						+ " uploaded_by, created_by, updated_by FROM procurement_quotation_file WHERE id = ?",
				"uq_procurement_quotation_file_current_content", fileId);
		refusedIn(this.a, "DELETE FROM procurement_quotation WHERE id = ?", "permission denied", second);
		refusedIn(this.a, "DELETE FROM procurement_quotation_file WHERE id = ?", "permission denied", fileId);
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
