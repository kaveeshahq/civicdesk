package com.civicdesk.transfer;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestCsrf;
import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestScans;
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
 * Scans that belong to transfers, end to end: the application, its real database and a real file
 * storage. Covers what is accepted, who may do what, and that one institution's files stay
 * out of every other institution's reach.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class TransferFileIT {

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

	private final Map<UUID, String[]> ends = new HashMap<>();

	@BeforeEach
	void anInstitutionWithAnItOfficer() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
	}

	private static String transfers(Institution institution) {
		return "/api/v1/institutions/" + institution.id() + "/transfers";
	}

	private static String files(Institution institution, String transferId) {
		return transfers(institution) + "/" + transferId + "/files";
	}

	private String files(String transferId) {
		return files(this.a, transferId);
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

	/** The two locations transfers here run between, made the first time an institution needs them. */
	private String[] endsOf(Institution institution) throws Exception {
		String[] ends = this.ends.get(institution.id());
		if (ends == null) {
			MockHttpSession admin = institution.administrator().session();
			String locations = "/api/v1/institutions/" + institution.id() + "/locations";
			ends = new String[] {
					id(as(admin,
							post(locations).content("{\"code\": \"POL\", \"name\": \"Polonnaruwa\", \"type\": \"CENTRE\"}"))),
					id(as(admin,
							post(locations).content("{\"code\": \"HO\", \"name\": \"Head Office\", \"type\": \"CENTRE\"}"))) };
			this.ends.put(institution.id(), ends);
		}
		return ends;
	}

	private String transfer(Institution institution, MockHttpSession session, String item) throws Exception {
		String[] ends = endsOf(institution);
		return id(as(session, post(transfers(institution)).content("""
				{"itemDescription": "%s", "reason": "For inspection at Head Office.",
				 "from": {"locationId": "%s"}, "to": {"locationId": "%s"}}
				""".formatted(item, ends[0], ends[1]))));
	}

	private String transfer(String item) throws Exception {
		return transfer(this.a, this.officer.session(), item);
	}

	/** Uploads the way a browser does: a form with one part named "file". */
	private ResultActions upload(MockHttpSession session, String url, String name, String claimedType, byte[] content)
			throws Exception {
		return this.mockMvc
			.perform(multipart(url).file(new MockMultipartFile("file", name, claimedType, content))
				.session(session)
				.with(csrf()));
	}

	private ResultActions upload(String transferId, String name, byte[] content) throws Exception {
		return upload(this.officer.session(), files(transferId), name, "application/pdf", content);
	}

	private ResultActions withdraw(MockHttpSession session, String transferId, String fileId, String reason)
			throws Exception {
		return as(session,
				post(files(transferId) + "/" + fileId + "/withdraw").content("{\"reason\": \"%s\"}".formatted(reason)));
	}

	/** A small PDF that differs from every other one made here. */
	private static byte[] pdf(String text) {
		return ("%PDF-1.7\n% " + text + " " + UUID.randomUUID() + "\n%%EOF\n").getBytes(StandardCharsets.UTF_8);
	}

	// --- attaching, listing and downloading -------------------------------------------------

	@Test
	void aScanIsAttachedListedAndDownloadedExactlyAsItWasUploaded() throws Exception {
		String transferId = transfer("Desktop computer, Dell OptiPlex 3080");
		byte[] scan = pdf("the signed handover note");

		MvcResult attached = upload(transferId, "PRC-ADM-2026-45.pdf", scan).andExpect(status().isCreated())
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
			.isEqualTo(files(transferId) + "/" + fileId + "/content");

		asOfficer(get(files(transferId))).andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].id").value(fileId))
			.andExpect(jsonPath("$[0].fileName").value("PRC-ADM-2026-45.pdf"))
			.andExpect(content().string(not(containsString("institutions/"))));
		asOfficer(get(files(transferId) + "/" + fileId + "/content")).andExpect(status().isOk())
			.andExpect(content().bytes(scan))
			.andExpect(content().contentType(MediaType.APPLICATION_PDF))
			.andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, scan.length))
			.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
			.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("PRC-ADM-2026-45.pdf")))
			.andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
			.andExpect(header().string("X-Content-Type-Options", "nosniff"));

		// The transfer says how many scans it has, and its history says who attached what.
		asOfficer(get(transfers(this.a) + "/" + transferId)).andExpect(jsonPath("$.fileCount").value(1));
		asOfficer(get(transfers(this.a))).andExpect(jsonPath("$.content[0].fileCount").value(1));
		asOfficer(get(transfers(this.a) + "/" + transferId + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("REQUESTED", "FILE_ADDED")))
			.andExpect(jsonPath("$.content[1].note").value("PRC-ADM-2026-45.pdf (PDF, " + scan.length + " bytes)"))
			.andExpect(jsonPath("$.content[1].actor.membershipId").value(this.officer.membershipId().toString()));
	}

	/** Where a file is kept names its institution first and says nothing about the file. */
	@Test
	void eachInstitutionsFilesAreKeptApartInTheStorage() throws Exception {
		String transferId = transfer("A computer with a handover note");
		byte[] scan = pdf("kept apart");
		String fileId = id(upload(transferId, "Confidential name.pdf", scan));

		String key = TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> this.jdbcTemplate
			.queryForObject("SELECT storage_key FROM equipment_transfer_file WHERE id = ?", String.class, UUID.fromString(fileId)));

		assertThat(key).startsWith("institutions/" + this.a.id() + "/transfers/" + transferId + "/")
			.doesNotContain("Confidential")
			.doesNotContain(fileId);
		try (var stored = this.storage.open(key)) {
			assertThat(stored.readAllBytes()).isEqualTo(scan);
		}
	}

	@Test
	void whatAFileIsIsDecidedFromItsContentAndItsNameIsTidiedToMatch() throws Exception {
		String transferId = transfer("A computer photographed before it left");

		upload(this.officer.session(), files(transferId), "C:\\Scans\\page one.PDF", "application/pdf", TestScans.PNG)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.contentType").value("image/png"))
			.andExpect(jsonPath("$.fileName").value("page one.png"));
		String photo = id(upload(this.officer.session(), files(transferId), "photo", "text/html", TestScans.JPEG)
			.andExpect(jsonPath("$.contentType").value("image/jpeg"))
			.andExpect(jsonPath("$.fileName").value("photo.jpg")));

		asOfficer(get(files(transferId) + "/" + photo + "/content"))
			.andExpect(content().contentType(MediaType.IMAGE_JPEG))
			.andExpect(content().bytes(TestScans.JPEG));
		asOfficer(get(files(transferId))).andExpect(jsonPath("$[*].fileName", contains("page one.png", "photo.jpg")));
	}

	@Test
	void aFileNameInSinhalaComesBackAsItWasGiven() throws Exception {
		String transferId = transfer("A computer with a Sinhala file name");
		String name = "\u0DC1\u0DCA\u200D\u0DBB\u0DD3 \u0DBD\u0D82\u0D9A\u0DCF.pdf";

		String fileId = id(upload(transferId, name, pdf("sinhala")).andExpect(jsonPath("$.fileName").value(name)));

		String disposition = asOfficer(get(files(transferId) + "/" + fileId + "/content")).andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getHeader(HttpHeaders.CONTENT_DISPOSITION);
		assertThat(disposition).startsWith("attachment;").contains("filename*=UTF-8''");
	}

	// --- what is refused ---------------------------------------------------------------------

	@Test
	void onlyRealPdfJpegAndPngFilesThatAreNotEmptyOrTooBigAreAccepted() throws Exception {
		String transferId = transfer("A computer nobody manages to attach anything to");
		byte[] tooBig = new byte[(int) Scan.MAX_SIZE_BYTES + 1];
		System.arraycopy(TestScans.PDF, 0, tooBig, 0, TestScans.PDF.length);

		upload(transferId, "notes.pdf", "Only text, whatever the name says".getBytes(StandardCharsets.UTF_8))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("file.type-not-allowed"));
		upload(transferId, "page.html", "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("file.type-not-allowed"));
		upload(transferId, "empty.pdf", new byte[0]).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("file.empty"));
		upload(transferId, "huge.pdf", tooBig).andExpect(status().is(413))
			.andExpect(jsonPath("$.code").value("file.too-large"))
			.andExpect(jsonPath("$.detail", containsString("10 MB")));
		// A form without the part named "file".
		this.mockMvc
			.perform(multipart(files(transferId))
				.file(new MockMultipartFile("document", "scan.pdf", "application/pdf", pdf("wrong part")))
				.session(this.officer.session())
				.with(csrf()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));

		asOfficer(get(files(transferId))).andExpect(jsonPath("$", empty()));
		asOfficer(get(transfers(this.a) + "/" + transferId)).andExpect(jsonPath("$.fileCount").value(0));
		asOfficer(get(transfers(this.a) + "/" + transferId + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("REQUESTED")));
	}

	@Test
	void anUploadMustBeAFormWithTheCsrfTokenInTheHeader() throws Exception {
		String transferId = transfer("A computer someone tries to forge an upload to");
		MockMultipartFile scan = new MockMultipartFile("file", "scan.pdf", "application/pdf", pdf("forged"));

		// What a form on another site could send: the session cookie, but no token header.
		this.mockMvc.perform(multipart(files(transferId)).file(scan).session(this.officer.session()))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.csrf-token-invalid"));
		this.mockMvc
			.perform(multipart(files(transferId)).file(scan).session(this.officer.session()).with(TestCsrf.mismatchedCsrf()))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.csrf-token-invalid"));
		// Not signed in at all.
		this.mockMvc.perform(multipart(files(transferId)).file(scan).with(csrf())).andExpect(status().isUnauthorized());
		// The file sent as JSON is not an upload.
		asOfficer(post(files(transferId)).content("{\"file\": \"JVBERi0=\"}")).andExpect(status().isUnsupportedMediaType());
		// And a form is accepted for uploads only.
		this.mockMvc
			.perform(multipart(transfers(this.a)).file(scan).session(this.officer.session()).with(csrf()))
			.andExpect(status().isUnsupportedMediaType())
			.andExpect(jsonPath("$.code").value("request.unsupported-media-type"));

		asOfficer(get(files(transferId))).andExpect(jsonPath("$", empty()));
	}

	@Test
	void theSameScanIsNotAttachedToATransferTwiceButMayBeAttachedToAnotherTransfer() throws Exception {
		String transferId = transfer("A computer");
		String otherTransferId = transfer("Another computer");
		byte[] scan = pdf("one scan");

		upload(transferId, "scan.pdf", scan).andExpect(status().isCreated());
		upload(transferId, "same scan under another name.pdf", scan).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.file-already-attached"));
		upload(otherTransferId, "scan.pdf", scan).andExpect(status().isCreated());

		asOfficer(get(files(transferId))).andExpect(jsonPath("$", hasSize(1)));
	}

	@Test
	void aTransferHoldsAtMostTwentyFilesAtATime() throws Exception {
		String transferId = transfer("A computer with a long handover note");
		String first = null;
		for (int page = 1; page <= TransferFile.MAX_PER_TRANSFER; page++) {
			String fileId = id(upload(transferId, "page-" + page + ".pdf", pdf("page " + page)));
			first = (first != null) ? first : fileId;
		}

		upload(transferId, "page-21.pdf", pdf("one too many")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.too-many-files"));

		// Withdrawing one makes room again.
		withdraw(this.officer.session(), transferId, first, "Blank page").andExpect(status().isOk());
		upload(transferId, "page-21.pdf", pdf("fits now")).andExpect(status().isCreated());
		asOfficer(get(transfers(this.a) + "/" + transferId)).andExpect(jsonPath("$.fileCount").value(20));
		asOfficer(get(files(transferId))).andExpect(jsonPath("$", hasSize(21)));
	}

	// --- withdrawing -------------------------------------------------------------------------

	@Test
	void aFileAttachedByMistakeIsWithdrawnWithAReasonAndNoLongerHandedOut() throws Exception {
		String transferId = transfer("A computer that got the wrong scan");
		byte[] scan = pdf("the wrong scan");
		String fileId = id(upload(transferId, "wrong.pdf", scan));
		JoinedMember admin = TestInstitutions.join(this.mockMvc, this.a, "INSTITUTION_ADMIN");

		withdraw(admin.session(), transferId, fileId, "   ").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		withdraw(admin.session(), transferId, fileId, "  Note of a different transfer  ").andExpect(status().isOk())
			.andExpect(jsonPath("$.withdrawn").value(true))
			.andExpect(jsonPath("$.withdrawnReason").value("Note of a different transfer"))
			.andExpect(jsonPath("$.withdrawnBy.membershipId").value(admin.membershipId().toString()))
			.andExpect(jsonPath("$.withdrawnAt").isNotEmpty())
			.andExpect(jsonPath("$.uploadedBy.membershipId").value(this.officer.membershipId().toString()));

		asOfficer(get(files(transferId) + "/" + fileId + "/content")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.file-withdrawn"));
		withdraw(admin.session(), transferId, fileId, "Again").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.file-withdrawn"));
		// It stays listed, marked, and the history says why it went.
		asOfficer(get(files(transferId))).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].withdrawn").value(true))
			.andExpect(jsonPath("$[0].withdrawnReason").value("Note of a different transfer"));
		asOfficer(get(transfers(this.a) + "/" + transferId)).andExpect(jsonPath("$.fileCount").value(0));
		asOfficer(get(transfers(this.a) + "/" + transferId + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("REQUESTED", "FILE_ADDED", "FILE_WITHDRAWN")))
			.andExpect(jsonPath("$.content[2].note").value("wrong.pdf: Note of a different transfer"))
			.andExpect(jsonPath("$.content[2].actor.membershipId").value(admin.membershipId().toString()));
		// The same scan can be attached again, for example to put it back.
		upload(transferId, "wrong.pdf", scan).andExpect(status().isCreated());
	}

	@Test
	void theFilesOfAWithdrawnTransferCanStillBeReadButNoLongerChanged() throws Exception {
		String transferId = transfer("A computer entered twice");
		byte[] scan = pdf("stays readable");
		String fileId = id(upload(transferId, "scan.pdf", scan));
		asOfficer(post(transfers(this.a) + "/" + transferId + "/withdraw").content("{\"reason\": \"Entered twice\"}"))
			.andExpect(status().isOk());

		upload(transferId, "another.pdf", pdf("too late")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.withdrawn"));
		withdraw(this.officer.session(), transferId, fileId, "Not needed").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("transfer.withdrawn"));

		asOfficer(get(files(transferId))).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].withdrawn").value(false));
		asOfficer(get(files(transferId) + "/" + fileId + "/content")).andExpect(status().isOk())
			.andExpect(content().bytes(scan));
	}

	@Test
	void aFileIsOnlyFoundUnderItsOwnTransfer() throws Exception {
		String transferId = transfer("The computer with the file");
		String otherTransferId = transfer("Another computer");
		String fileId = id(upload(transferId, "scan.pdf", pdf("under its own transfer")));
		String unknown = UUID.randomUUID().toString();

		asOfficer(get(files(otherTransferId) + "/" + fileId + "/content")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("transfer.file-not-found"));
		withdraw(this.officer.session(), otherTransferId, fileId, "Not mine").andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("transfer.file-not-found"));
		asOfficer(get(files(transferId) + "/" + unknown + "/content")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("transfer.file-not-found"));
		asOfficer(get(files(unknown))).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("transfer.not-found"));
		asOfficer(get(files(unknown) + "/" + fileId + "/content")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("transfer.not-found"));
		upload(unknown, "scan.pdf", pdf("no such transfer")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("transfer.not-found"));
		asOfficer(get(files(transferId) + "/not-an-id/content")).andExpect(status().isBadRequest());
	}

	// --- who may do what ---------------------------------------------------------------------

	/**
	 * Staff and department managers may see a transfer's basic facts when it belongs to their
	 * case. That never reaches as far as the scanned copies.
	 */
	@Test
	void onlyThoseWhoLookAfterTransfersReachTheirFiles() throws Exception {
		String transferId = transfer("Confidential computer");
		String fileId = id(upload(transferId, "scan.pdf", pdf("for IT staff only")));
		JoinedMember staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember manager = TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER");
		// The transfer even belongs to a case the staff member reported.
		String caseId = id(as(staff.session(), post("/api/v1/institutions/" + this.a.id() + "/cases").content("""
				{"type": "EQUIPMENT_REPAIR", "category": "COMPUTER", "title": "Computer will not start",
				 "description": "No power light."}
				""")));
		asOfficer(put(transfers(this.a) + "/" + transferId + "/case/" + caseId)).andExpect(status().isOk());
		as(staff.session(), get("/api/v1/institutions/" + this.a.id() + "/cases/" + caseId + "/transfers"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].itemDescription").value("Confidential computer"))
			.andExpect(jsonPath("$[0].fileCount").doesNotExist())
			.andExpect(content().string(not(containsString("scan.pdf"))));

		for (JoinedMember outsider : List.of(staff, manager)) {
			as(outsider.session(), get(files(transferId))).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("auth.forbidden"));
			as(outsider.session(), get(files(transferId) + "/" + fileId + "/content")).andExpect(status().isForbidden())
				.andExpect(content().string(not(containsString("%PDF"))));
			upload(outsider.session(), files(transferId), "planted.pdf", "application/pdf", pdf("planted"))
				.andExpect(status().isForbidden());
			withdraw(outsider.session(), transferId, fileId, "Not wanted").andExpect(status().isForbidden());
		}
		this.mockMvc.perform(get(files(transferId) + "/" + fileId + "/content")).andExpect(status().isUnauthorized());

		asOfficer(get(files(transferId))).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].withdrawn").value(false));
		// The institution's administrator looks after transfers too.
		as(this.a.administrator().session(), get(files(transferId) + "/" + fileId + "/content"))
			.andExpect(status().isOk());
	}

	// --- institutions are kept apart ---------------------------------------------------------

	@Test
	void anotherInstitutionCannotSeeDownloadAddToOrWithdrawAFile() throws Exception {
		Institution b = TestInstitutions.createActive(this.mockMvc);
		MockHttpSession adminOfB = b.administrator().session();
		String transferOfA = transfer("A's confidential computer");
		byte[] scan = pdf("A's confidential scan");
		String fileOfA = id(upload(transferOfA, "confidential.pdf", scan));
		String transferOfB = transfer(b, adminOfB, "B's own computer");

		// Through B's own address, A's transfer and file do not exist.
		as(adminOfB, get(files(b, transferOfA))).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("transfer.not-found"));
		as(adminOfB, get(files(b, transferOfA) + "/" + fileOfA + "/content")).andExpect(status().isNotFound());
		as(adminOfB, get(files(b, transferOfB) + "/" + fileOfA + "/content")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("transfer.file-not-found"));
		upload(adminOfB, files(b, transferOfA), "planted.pdf", "application/pdf", pdf("planted")).andExpect(status().isNotFound());
		as(adminOfB, post(files(b, transferOfA) + "/" + fileOfA + "/withdraw").content("{\"reason\": \"Mine now\"}"))
			.andExpect(status().isNotFound());
		as(adminOfB, post(files(b, transferOfB) + "/" + fileOfA + "/withdraw").content("{\"reason\": \"Mine now\"}"))
			.andExpect(status().isNotFound());
		// Through A's address, B's administrator is nobody.
		as(adminOfB, get(files(this.a, transferOfA))).andExpect(status().isNotFound());
		as(adminOfB, get(files(this.a, transferOfA) + "/" + fileOfA + "/content")).andExpect(status().isNotFound())
			.andExpect(content().string(not(containsString("%PDF"))));
		upload(adminOfB, files(this.a, transferOfA), "planted.pdf", "application/pdf", pdf("planted"))
			.andExpect(status().isNotFound());

		as(adminOfB, get(files(b, transferOfB))).andExpect(jsonPath("$", empty()));
		asOfficer(get(files(transferOfA))).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].withdrawn").value(false));
		asOfficer(get(files(transferOfA) + "/" + fileOfA + "/content")).andExpect(content().bytes(scan));
	}

	/** The database itself keeps the records of files apart, and ties each to its own institution's transfer. */
	@Test
	void theDatabaseKeepsFileRecordsApartForPlainSql() throws Exception {
		Institution b = TestInstitutions.createActive(this.mockMvc);
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, b, "IT_OFFICER");
		UUID transferOfA = UUID.fromString(transfer("A's computer"));
		id(upload(transferOfA.toString(), "a.pdf", pdf("A's scan")));
		String transferOfB = transfer(b, officerOfB.session(), "B's computer");
		id(upload(officerOfB.session(), files(b, transferOfB), "b.pdf", "application/pdf", pdf("B's scan")));
		UUID admin = TestData.adminId(this.jdbcTemplate);

		List<String> namesSeenByB = TestData.inInstitution(this.transactionTemplate, b.id(),
				() -> this.jdbcTemplate.queryForList("SELECT file_name FROM equipment_transfer_file", String.class));
		Integer changedByB = TestData.inInstitution(this.transactionTemplate, b.id(),
				() -> this.jdbcTemplate.update("UPDATE equipment_transfer_file SET withdrawn_reason = withdrawn_reason"));
		Long seenByNobody = this.transactionTemplate
			.execute((status) -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM equipment_transfer_file", Long.class));

		assertThat(namesSeenByB).containsExactly("b.pdf");
		assertThat(changedByB).isEqualTo(1);
		assertThat(seenByNobody).isZero();
		// B cannot hang a file on A's transfer, whichever institution it claims the file is for.
		String insert = """
				INSERT INTO equipment_transfer_file (institution_id, transfer_id, file_name, content_type, size_bytes, sha256,
				                         storage_key, uploaded_by, created_by, updated_by)
				VALUES (?, ?, 'planted.pdf', 'application/pdf', 10, repeat('a', 64), ?, ?, ?, ?)
				""";
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, b.id(),
					() -> this.jdbcTemplate.update(insert, b.id(), transferOfA, "planted/" + UUID.randomUUID(),
							officerOfB.membershipId(), admin, admin)))
			.rootCause()
			.hasMessageContaining("fk_equipment_transfer_file_transfer");
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, b.id(),
					() -> this.jdbcTemplate.update(insert, this.a.id(), transferOfA, "planted/" + UUID.randomUUID(),
							this.officer.membershipId(), admin, admin)))
			.rootCause()
			.hasMessageContaining("row-level security");
	}

	/** The rules about files hold even for SQL that skips the application, and no record can be erased. */
	@Test
	void theDatabaseHoldsTheRulesAboutFilesItself() throws Exception {
		String transferId = transfer("A computer with a handover note");
		byte[] scan = pdf("held by the database");
		UUID fileId = UUID.fromString(id(upload(transferId, "scan.pdf", scan)));
		Map<String, Object> row = TestData.inInstitution(this.transactionTemplate, this.a.id(),
				() -> this.jdbcTemplate.queryForMap("SELECT * FROM equipment_transfer_file WHERE id = ?", fileId));

		refused("UPDATE equipment_transfer_file SET content_type = 'text/html' WHERE id = ?", fileId, "ck_equipment_transfer_file_content_type");
		refused("UPDATE equipment_transfer_file SET size_bytes = 0 WHERE id = ?", fileId, "ck_equipment_transfer_file_size");
		refused("UPDATE equipment_transfer_file SET size_bytes = 10485761 WHERE id = ?", fileId, "ck_equipment_transfer_file_size");
		refused("UPDATE equipment_transfer_file SET sha256 = 'ABC' WHERE id = ?", fileId, "ck_equipment_transfer_file_sha256");
		refused("UPDATE equipment_transfer_file SET file_name = ' ' WHERE id = ?", fileId, "ck_equipment_transfer_file_name");
		refused("UPDATE equipment_transfer_file SET withdrawn_at = now() WHERE id = ?", fileId, "ck_equipment_transfer_file_withdrawn");
		refused("UPDATE equipment_transfer_file SET withdrawn_reason = 'No who or when' WHERE id = ?", fileId,
				"ck_equipment_transfer_file_withdrawn");
		// A second record of the same scan on the same transfer.
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update("""
							INSERT INTO equipment_transfer_file (institution_id, transfer_id, file_name, content_type, size_bytes,
							                         sha256, storage_key, uploaded_by, created_by, updated_by)
							VALUES (?, ?, 'copy.pdf', 'application/pdf', ?, ?, ?, ?, ?, ?)
							""", this.a.id(), row.get("transfer_id"), scan.length, row.get("sha256"),
							"copies/" + UUID.randomUUID(), row.get("uploaded_by"), row.get("created_by"),
							row.get("updated_by"))))
			.rootCause()
			.hasMessageContaining("uq_equipment_transfer_file_current_content");
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update("DELETE FROM equipment_transfer_file")))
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
