package com.civicdesk.correspondence;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestCsrf;
import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.Institution;
import com.civicdesk.TestInstitutions.JoinedMember;
import com.civicdesk.shared.storage.DocumentStorage;
import com.civicdesk.shared.storage.Scan;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import static com.civicdesk.TestCsrf.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Scanned copies of letters, end to end: the application, its real database and a real file
 * storage. Covers what is accepted, who may do what, and that one institution's files stay
 * out of every other institution's reach.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class LetterFileIT {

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

	private JoinedMember officer;

	@BeforeEach
	void anInstitutionWithAnItOfficer() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
	}

	private static String letters(Institution institution) {
		return "/api/v1/institutions/" + institution.id() + "/letters";
	}

	private static String files(Institution institution, String letterId) {
		return letters(institution) + "/" + letterId + "/files";
	}

	private String files(String letterId) {
		return files(this.a, letterId);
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

	private String letter(Institution institution, MockHttpSession session, String subject) throws Exception {
		return id(as(session, post(letters(institution)).content("""
				{"direction": "INCOMING", "referenceNumber": "PRC/ADM/2026/45", "subject": "%s", "letterDate": "%s",
				 "correspondent": "Polonnaruwa Rehabilitation Centre", "receivedOn": "%s"}
				""".formatted(subject, TODAY.minusDays(5), TODAY.minusDays(1)))));
	}

	private String letter(String subject) throws Exception {
		return letter(this.a, this.officer.session(), subject);
	}

	/** Uploads the way a browser does: a form with one part named "file". */
	private ResultActions upload(MockHttpSession session, String url, String name, String claimedType, byte[] content)
			throws Exception {
		return this.mockMvc
			.perform(multipart(url).file(new MockMultipartFile("file", name, claimedType, content))
				.session(session)
				.with(csrf()));
	}

	private ResultActions upload(String letterId, String name, byte[] content) throws Exception {
		return upload(this.officer.session(), files(letterId), name, "application/pdf", content);
	}

	private ResultActions withdraw(MockHttpSession session, String letterId, String fileId, String reason)
			throws Exception {
		return as(session,
				post(files(letterId) + "/" + fileId + "/withdraw").content("{\"reason\": \"%s\"}".formatted(reason)));
	}

	/** A small PDF that differs from every other one made here. */
	private static byte[] pdf(String text) {
		return ("%PDF-1.7\n% " + text + " " + UUID.randomUUID() + "\n%%EOF\n").getBytes(StandardCharsets.UTF_8);
	}

	// --- attaching, listing and downloading -------------------------------------------------

	@Test
	void aScanIsAttachedListedAndDownloadedExactlyAsItWasUploaded() throws Exception {
		String letterId = letter("Request for a replacement printer");
		byte[] scan = pdf("the signed letter");

		MvcResult attached = upload(letterId, "PRC-ADM-2026-45.pdf", scan).andExpect(status().isCreated())
			.andExpect(jsonPath("$.fileName").value("PRC-ADM-2026-45.pdf"))
			.andExpect(jsonPath("$.contentType").value("application/pdf"))
			.andExpect(jsonPath("$.sizeBytes").value(scan.length))
			.andExpect(jsonPath("$.sha256").isNotEmpty())
			.andExpect(jsonPath("$.uploadedBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.uploadedAt").isNotEmpty())
			.andExpect(jsonPath("$.withdrawn").value(false))
			.andExpect(jsonPath("$.storageKey").doesNotExist())
			.andReturn();
		String fileId = JsonPath.read(attached.getResponse().getContentAsString(), "$.id");
		assertThat(attached.getResponse().getHeader(HttpHeaders.LOCATION))
			.isEqualTo(files(letterId) + "/" + fileId + "/content");

		asOfficer(get(files(letterId))).andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].id").value(fileId))
			.andExpect(jsonPath("$[0].fileName").value("PRC-ADM-2026-45.pdf"))
			.andExpect(content().string(not(containsString("institutions/"))));
		asOfficer(get(files(letterId) + "/" + fileId + "/content")).andExpect(status().isOk())
			.andExpect(content().bytes(scan))
			.andExpect(content().contentType(MediaType.APPLICATION_PDF))
			.andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, scan.length))
			.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
			.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("PRC-ADM-2026-45.pdf")))
			.andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
			.andExpect(header().string("X-Content-Type-Options", "nosniff"));

		// The letter says how many scans it has, and its history says who attached what.
		asOfficer(get(letters(this.a) + "/" + letterId)).andExpect(jsonPath("$.fileCount").value(1));
		asOfficer(get(letters(this.a))).andExpect(jsonPath("$.content[0].fileCount").value(1));
		asOfficer(get(letters(this.a) + "/" + letterId + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("RECORDED", "FILE_ADDED")))
			.andExpect(jsonPath("$.content[1].note").value("PRC-ADM-2026-45.pdf (PDF, " + scan.length + " bytes)"))
			.andExpect(jsonPath("$.content[1].actor.membershipId").value(this.officer.membershipId().toString()));
	}

	/** Where a file is kept names its institution first and says nothing about the file. */
	@Test
	void eachInstitutionsFilesAreKeptApartInTheStorage() throws Exception {
		String letterId = letter("A letter with a scan");
		byte[] scan = pdf("kept apart");
		String fileId = id(upload(letterId, "Confidential name.pdf", scan));

		String key = TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> this.jdbcTemplate
			.queryForObject("SELECT storage_key FROM letter_file WHERE id = ?", String.class, UUID.fromString(fileId)));

		assertThat(key).startsWith("institutions/" + this.a.id() + "/letters/" + letterId + "/")
			.doesNotContain("Confidential")
			.doesNotContain(fileId);
		try (var stored = this.storage.open(key)) {
			assertThat(stored.readAllBytes()).isEqualTo(scan);
		}
	}

	@Test
	void whatAFileIsIsDecidedFromItsContentAndItsNameIsTidiedToMatch() throws Exception {
		String letterId = letter("A letter with pictures");

		upload(this.officer.session(), files(letterId), "C:\\Scans\\page one.PDF", "application/pdf", LetterFileTest.PNG)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.contentType").value("image/png"))
			.andExpect(jsonPath("$.fileName").value("page one.png"));
		String photo = id(upload(this.officer.session(), files(letterId), "photo", "text/html", LetterFileTest.JPEG)
			.andExpect(jsonPath("$.contentType").value("image/jpeg"))
			.andExpect(jsonPath("$.fileName").value("photo.jpg")));

		asOfficer(get(files(letterId) + "/" + photo + "/content"))
			.andExpect(content().contentType(MediaType.IMAGE_JPEG))
			.andExpect(content().bytes(LetterFileTest.JPEG));
		asOfficer(get(files(letterId))).andExpect(jsonPath("$[*].fileName", contains("page one.png", "photo.jpg")));
	}

	@Test
	void aFileNameInSinhalaComesBackAsItWasGiven() throws Exception {
		String letterId = letter("A letter with a Sinhala file name");
		String name = "\u0DC1\u0DCA\u200D\u0DBB\u0DD3 \u0DBD\u0D82\u0D9A\u0DCF.pdf";

		String fileId = id(upload(letterId, name, pdf("sinhala")).andExpect(jsonPath("$.fileName").value(name)));

		String disposition = asOfficer(get(files(letterId) + "/" + fileId + "/content")).andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getHeader(HttpHeaders.CONTENT_DISPOSITION);
		assertThat(disposition).startsWith("attachment;").contains("filename*=UTF-8''");
	}

	// --- what is refused ---------------------------------------------------------------------

	@Test
	void onlyRealPdfJpegAndPngFilesThatAreNotEmptyOrTooBigAreAccepted() throws Exception {
		String letterId = letter("A letter nobody manages to attach anything to");
		byte[] tooBig = new byte[(int) Scan.MAX_SIZE_BYTES + 1];
		System.arraycopy(LetterFileTest.PDF, 0, tooBig, 0, LetterFileTest.PDF.length);

		upload(letterId, "notes.pdf", "Only text, whatever the name says".getBytes(StandardCharsets.UTF_8))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("file.type-not-allowed"));
		upload(letterId, "page.html", "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("file.type-not-allowed"));
		upload(letterId, "empty.pdf", new byte[0]).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("file.empty"));
		upload(letterId, "huge.pdf", tooBig).andExpect(status().is(413))
			.andExpect(jsonPath("$.code").value("file.too-large"))
			.andExpect(jsonPath("$.detail", containsString("10 MB")));
		// A form without the part named "file".
		this.mockMvc
			.perform(multipart(files(letterId))
				.file(new MockMultipartFile("document", "scan.pdf", "application/pdf", pdf("wrong part")))
				.session(this.officer.session())
				.with(csrf()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));

		asOfficer(get(files(letterId))).andExpect(jsonPath("$", empty()));
		asOfficer(get(letters(this.a) + "/" + letterId)).andExpect(jsonPath("$.fileCount").value(0));
		asOfficer(get(letters(this.a) + "/" + letterId + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("RECORDED")));
	}

	@Test
	void anUploadMustBeAFormWithTheCsrfTokenInTheHeader() throws Exception {
		String letterId = letter("A letter someone tries to forge an upload to");
		MockMultipartFile scan = new MockMultipartFile("file", "scan.pdf", "application/pdf", pdf("forged"));

		// What a form on another site could send: the session cookie, but no token header.
		this.mockMvc.perform(multipart(files(letterId)).file(scan).session(this.officer.session()))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.csrf-token-invalid"));
		this.mockMvc
			.perform(multipart(files(letterId)).file(scan).session(this.officer.session()).with(TestCsrf.mismatchedCsrf()))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.csrf-token-invalid"));
		// Not signed in at all.
		this.mockMvc.perform(multipart(files(letterId)).file(scan).with(csrf())).andExpect(status().isUnauthorized());
		// The file sent as JSON is not an upload.
		asOfficer(post(files(letterId)).content("{\"file\": \"JVBERi0=\"}")).andExpect(status().isUnsupportedMediaType());
		// And a form is accepted for uploads only.
		this.mockMvc
			.perform(multipart(letters(this.a)).file(scan).session(this.officer.session()).with(csrf()))
			.andExpect(status().isUnsupportedMediaType())
			.andExpect(jsonPath("$.code").value("request.unsupported-media-type"));

		asOfficer(get(files(letterId))).andExpect(jsonPath("$", empty()));
	}

	@Test
	void theSameScanIsNotAttachedToALetterTwiceButMayBeAttachedToAnotherLetter() throws Exception {
		String letterId = letter("A letter");
		String otherLetterId = letter("Another letter");
		byte[] scan = pdf("one scan");

		upload(letterId, "scan.pdf", scan).andExpect(status().isCreated());
		upload(letterId, "same scan under another name.pdf", scan).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.file-already-attached"));
		upload(otherLetterId, "scan.pdf", scan).andExpect(status().isCreated());

		asOfficer(get(files(letterId))).andExpect(jsonPath("$", hasSize(1)));
	}

	@Test
	void aLetterHoldsAtMostTwentyFilesAtATime() throws Exception {
		String letterId = letter("A letter with many pages");
		String first = null;
		for (int page = 1; page <= LetterFile.MAX_PER_LETTER; page++) {
			String fileId = id(upload(letterId, "page-" + page + ".pdf", pdf("page " + page)));
			first = (first != null) ? first : fileId;
		}

		upload(letterId, "page-21.pdf", pdf("one too many")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.too-many-files"));

		// Withdrawing one makes room again.
		withdraw(this.officer.session(), letterId, first, "Blank page").andExpect(status().isOk());
		upload(letterId, "page-21.pdf", pdf("fits now")).andExpect(status().isCreated());
		asOfficer(get(letters(this.a) + "/" + letterId)).andExpect(jsonPath("$.fileCount").value(20));
		asOfficer(get(files(letterId))).andExpect(jsonPath("$", hasSize(21)));
	}

	// --- withdrawing -------------------------------------------------------------------------

	@Test
	void aFileAttachedByMistakeIsWithdrawnWithAReasonAndNoLongerHandedOut() throws Exception {
		String letterId = letter("A letter that got the wrong scan");
		byte[] scan = pdf("the wrong scan");
		String fileId = id(upload(letterId, "wrong.pdf", scan));
		JoinedMember admin = TestInstitutions.join(this.mockMvc, this.a, "INSTITUTION_ADMIN");

		withdraw(admin.session(), letterId, fileId, "   ").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		withdraw(admin.session(), letterId, fileId, "  Scan of a different letter  ").andExpect(status().isOk())
			.andExpect(jsonPath("$.withdrawn").value(true))
			.andExpect(jsonPath("$.withdrawnReason").value("Scan of a different letter"))
			.andExpect(jsonPath("$.withdrawnBy.membershipId").value(admin.membershipId().toString()))
			.andExpect(jsonPath("$.withdrawnAt").isNotEmpty())
			.andExpect(jsonPath("$.uploadedBy.membershipId").value(this.officer.membershipId().toString()));

		asOfficer(get(files(letterId) + "/" + fileId + "/content")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.file-withdrawn"));
		withdraw(admin.session(), letterId, fileId, "Again").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.file-withdrawn"));
		// It stays listed, marked, and the history says why it went.
		asOfficer(get(files(letterId))).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].withdrawn").value(true))
			.andExpect(jsonPath("$[0].withdrawnReason").value("Scan of a different letter"));
		asOfficer(get(letters(this.a) + "/" + letterId)).andExpect(jsonPath("$.fileCount").value(0));
		asOfficer(get(letters(this.a) + "/" + letterId + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("RECORDED", "FILE_ADDED", "FILE_WITHDRAWN")))
			.andExpect(jsonPath("$.content[2].note").value("wrong.pdf: Scan of a different letter"))
			.andExpect(jsonPath("$.content[2].actor.membershipId").value(admin.membershipId().toString()));
		// The same scan can be attached again, for example to put it back.
		upload(letterId, "wrong.pdf", scan).andExpect(status().isCreated());
	}

	@Test
	void theFilesOfAWithdrawnLetterCanStillBeReadButNoLongerChanged() throws Exception {
		String letterId = letter("A letter entered twice");
		byte[] scan = pdf("stays readable");
		String fileId = id(upload(letterId, "scan.pdf", scan));
		asOfficer(post(letters(this.a) + "/" + letterId + "/withdraw").content("{\"reason\": \"Entered twice\"}"))
			.andExpect(status().isOk());

		upload(letterId, "another.pdf", pdf("too late")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.withdrawn"));
		withdraw(this.officer.session(), letterId, fileId, "Not needed").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("letter.withdrawn"));

		asOfficer(get(files(letterId))).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].withdrawn").value(false));
		asOfficer(get(files(letterId) + "/" + fileId + "/content")).andExpect(status().isOk())
			.andExpect(content().bytes(scan));
	}

	@Test
	void aFileIsOnlyFoundUnderItsOwnLetter() throws Exception {
		String letterId = letter("The letter with the file");
		String otherLetterId = letter("Another letter");
		String fileId = id(upload(letterId, "scan.pdf", pdf("under its own letter")));
		String unknown = UUID.randomUUID().toString();

		asOfficer(get(files(otherLetterId) + "/" + fileId + "/content")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("letter.file-not-found"));
		withdraw(this.officer.session(), otherLetterId, fileId, "Not mine").andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("letter.file-not-found"));
		asOfficer(get(files(letterId) + "/" + unknown + "/content")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("letter.file-not-found"));
		asOfficer(get(files(unknown))).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("letter.not-found"));
		asOfficer(get(files(unknown) + "/" + fileId + "/content")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("letter.not-found"));
		upload(unknown, "scan.pdf", pdf("no such letter")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("letter.not-found"));
		asOfficer(get(files(letterId) + "/not-an-id/content")).andExpect(status().isBadRequest());
	}

	// --- who may do what ---------------------------------------------------------------------

	/**
	 * Staff and department managers may see a letter's basic facts when it is linked to their
	 * case. That never reaches as far as the scanned copies.
	 */
	@Test
	void onlyThoseWhoKeepTheRegisterReachItsFiles() throws Exception {
		String letterId = letter("Confidential letter");
		String fileId = id(upload(letterId, "scan.pdf", pdf("for IT staff only")));
		JoinedMember staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember manager = TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER");
		// The letter is even linked to a case the staff member reported.
		String caseId = id(as(staff.session(), post("/api/v1/institutions/" + this.a.id() + "/cases").content("""
				{"type": "EQUIPMENT_REPAIR", "category": "COMPUTER", "title": "Computer will not start",
				 "description": "No power light."}
				""")));
		asOfficer(put(letters(this.a) + "/" + letterId + "/cases/" + caseId)).andExpect(status().isOk());
		as(staff.session(), get("/api/v1/institutions/" + this.a.id() + "/cases/" + caseId + "/letters"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].subject").value("Confidential letter"))
			.andExpect(jsonPath("$[0].fileCount").doesNotExist())
			.andExpect(content().string(not(containsString("scan.pdf"))));

		for (JoinedMember outsider : List.of(staff, manager)) {
			as(outsider.session(), get(files(letterId))).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("auth.forbidden"));
			as(outsider.session(), get(files(letterId) + "/" + fileId + "/content")).andExpect(status().isForbidden())
				.andExpect(content().string(not(containsString("%PDF"))));
			upload(outsider.session(), files(letterId), "planted.pdf", "application/pdf", pdf("planted"))
				.andExpect(status().isForbidden());
			withdraw(outsider.session(), letterId, fileId, "Not wanted").andExpect(status().isForbidden());
		}
		this.mockMvc.perform(get(files(letterId) + "/" + fileId + "/content")).andExpect(status().isUnauthorized());

		asOfficer(get(files(letterId))).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].withdrawn").value(false));
		// The institution's administrator keeps the register too.
		as(this.a.administrator().session(), get(files(letterId) + "/" + fileId + "/content"))
			.andExpect(status().isOk());
	}

	// --- institutions are kept apart ---------------------------------------------------------

	@Test
	void anotherInstitutionCannotSeeDownloadAddToOrWithdrawAFile() throws Exception {
		Institution b = TestInstitutions.createActive(this.mockMvc);
		MockHttpSession adminOfB = b.administrator().session();
		String letterOfA = letter("A's confidential letter");
		byte[] scan = pdf("A's confidential scan");
		String fileOfA = id(upload(letterOfA, "confidential.pdf", scan));
		String letterOfB = letter(b, adminOfB, "B's own letter");

		// Through B's own address, A's letter and file do not exist.
		as(adminOfB, get(files(b, letterOfA))).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("letter.not-found"));
		as(adminOfB, get(files(b, letterOfA) + "/" + fileOfA + "/content")).andExpect(status().isNotFound());
		as(adminOfB, get(files(b, letterOfB) + "/" + fileOfA + "/content")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("letter.file-not-found"));
		upload(adminOfB, files(b, letterOfA), "planted.pdf", "application/pdf", pdf("planted")).andExpect(status().isNotFound());
		as(adminOfB, post(files(b, letterOfA) + "/" + fileOfA + "/withdraw").content("{\"reason\": \"Mine now\"}"))
			.andExpect(status().isNotFound());
		as(adminOfB, post(files(b, letterOfB) + "/" + fileOfA + "/withdraw").content("{\"reason\": \"Mine now\"}"))
			.andExpect(status().isNotFound());
		// Through A's address, B's administrator is nobody.
		as(adminOfB, get(files(this.a, letterOfA))).andExpect(status().isNotFound());
		as(adminOfB, get(files(this.a, letterOfA) + "/" + fileOfA + "/content")).andExpect(status().isNotFound())
			.andExpect(content().string(not(containsString("%PDF"))));
		upload(adminOfB, files(this.a, letterOfA), "planted.pdf", "application/pdf", pdf("planted"))
			.andExpect(status().isNotFound());

		as(adminOfB, get(files(b, letterOfB))).andExpect(jsonPath("$", empty()));
		asOfficer(get(files(letterOfA))).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].withdrawn").value(false));
		asOfficer(get(files(letterOfA) + "/" + fileOfA + "/content")).andExpect(content().bytes(scan));
	}

	/** The database itself keeps the records of files apart, and ties each to its own institution's letter. */
	@Test
	void theDatabaseKeepsFileRecordsApartForPlainSql() throws Exception {
		Institution b = TestInstitutions.createActive(this.mockMvc);
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, b, "IT_OFFICER");
		UUID letterOfA = UUID.fromString(letter("A's letter"));
		id(upload(letterOfA.toString(), "a.pdf", pdf("A's scan")));
		String letterOfB = letter(b, officerOfB.session(), "B's letter");
		id(upload(officerOfB.session(), files(b, letterOfB), "b.pdf", "application/pdf", pdf("B's scan")));
		UUID admin = TestData.adminId(this.jdbcTemplate);

		List<String> namesSeenByB = TestData.inInstitution(this.transactionTemplate, b.id(),
				() -> this.jdbcTemplate.queryForList("SELECT file_name FROM letter_file", String.class));
		Integer changedByB = TestData.inInstitution(this.transactionTemplate, b.id(),
				() -> this.jdbcTemplate.update("UPDATE letter_file SET withdrawn_reason = withdrawn_reason"));
		Long seenByNobody = this.transactionTemplate
			.execute((status) -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM letter_file", Long.class));

		assertThat(namesSeenByB).containsExactly("b.pdf");
		assertThat(changedByB).isEqualTo(1);
		assertThat(seenByNobody).isZero();
		// B cannot hang a file on A's letter, whichever institution it claims the file is for.
		String insert = """
				INSERT INTO letter_file (institution_id, letter_id, file_name, content_type, size_bytes, sha256,
				                         storage_key, uploaded_by, created_by, updated_by)
				VALUES (?, ?, 'planted.pdf', 'application/pdf', 10, repeat('a', 64), ?, ?, ?, ?)
				""";
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, b.id(),
					() -> this.jdbcTemplate.update(insert, b.id(), letterOfA, "planted/" + UUID.randomUUID(),
							officerOfB.membershipId(), admin, admin)))
			.rootCause()
			.hasMessageContaining("fk_letter_file_letter");
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, b.id(),
					() -> this.jdbcTemplate.update(insert, this.a.id(), letterOfA, "planted/" + UUID.randomUUID(),
							this.officer.membershipId(), admin, admin)))
			.rootCause()
			.hasMessageContaining("row-level security");
	}

	/** The rules about files hold even for SQL that skips the application, and no record can be erased. */
	@Test
	void theDatabaseHoldsTheRulesAboutFilesItself() throws Exception {
		String letterId = letter("A letter with a scan");
		byte[] scan = pdf("held by the database");
		UUID fileId = UUID.fromString(id(upload(letterId, "scan.pdf", scan)));
		Map<String, Object> row = TestData.inInstitution(this.transactionTemplate, this.a.id(),
				() -> this.jdbcTemplate.queryForMap("SELECT * FROM letter_file WHERE id = ?", fileId));

		refused("UPDATE letter_file SET content_type = 'text/html' WHERE id = ?", fileId, "ck_letter_file_content_type");
		refused("UPDATE letter_file SET size_bytes = 0 WHERE id = ?", fileId, "ck_letter_file_size");
		refused("UPDATE letter_file SET size_bytes = 10485761 WHERE id = ?", fileId, "ck_letter_file_size");
		refused("UPDATE letter_file SET sha256 = 'ABC' WHERE id = ?", fileId, "ck_letter_file_sha256");
		refused("UPDATE letter_file SET file_name = ' ' WHERE id = ?", fileId, "ck_letter_file_name");
		refused("UPDATE letter_file SET withdrawn_at = now() WHERE id = ?", fileId, "ck_letter_file_withdrawn");
		refused("UPDATE letter_file SET withdrawn_reason = 'No who or when' WHERE id = ?", fileId,
				"ck_letter_file_withdrawn");
		// A second record of the same scan on the same letter.
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update("""
							INSERT INTO letter_file (institution_id, letter_id, file_name, content_type, size_bytes,
							                         sha256, storage_key, uploaded_by, created_by, updated_by)
							VALUES (?, ?, 'copy.pdf', 'application/pdf', ?, ?, ?, ?, ?, ?)
							""", this.a.id(), row.get("letter_id"), scan.length, row.get("sha256"),
							"copies/" + UUID.randomUUID(), row.get("uploaded_by"), row.get("created_by"),
							row.get("updated_by"))))
			.rootCause()
			.hasMessageContaining("uq_letter_file_current_content");
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update("DELETE FROM letter_file")))
			.rootCause()
			.hasMessageContaining("permission denied");
	}

	private void refused(String sql, UUID fileId, String constraint) {
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update(sql, fileId)))
			.as(sql)
			.rootCause()
			.hasMessageContaining(constraint);
	}

}
