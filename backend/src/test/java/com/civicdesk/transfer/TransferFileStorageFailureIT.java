package com.civicdesk.transfer;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.Institution;
import com.civicdesk.TestInstitutions.JoinedMember;
import com.civicdesk.shared.storage.DocumentStorage;
import com.civicdesk.shared.storage.DocumentStorageException;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static com.civicdesk.TestCsrf.csrf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What happens to a transfer's files when the file storage fails. The storage here is the real
 * one, made to fail at chosen moments.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class TransferFileStorageFailureIT {

	@Autowired
	private MockMvc mockMvc;

	@MockitoSpyBean
	private DocumentStorage storage;

	private Institution a;

	private JoinedMember officer;

	private String transferId;

	@BeforeEach
	void anItOfficerWithATransfer() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		String centre = id(as(this.a.administrator().session(), post(base() + "/locations")
			.content("{\"code\": \"POL\", \"name\": \"Polonnaruwa Rehabilitation Centre\", \"type\": \"CENTRE\"}")));
		String headOffice = id(as(this.a.administrator().session(),
				post(base() + "/locations").content("{\"code\": \"HO\", \"name\": \"Head Office\", \"type\": \"CENTRE\"}")));
		this.transferId = id(as(this.officer.session(), post(transfer()).content("""
				{"itemDescription": "Laser printer", "reason": "For inspection at Head Office.",
				 "from": {"locationId": "%s"}, "to": {"locationId": "%s"}}
				""".formatted(centre, headOffice))));
	}

	private String base() {
		return "/api/v1/institutions/" + this.a.id();
	}

	private String transfer() {
		return base() + "/transfers";
	}

	private String files() {
		return transfer() + "/" + this.transferId + "/files";
	}

	private ResultActions as(MockHttpSession session, MockHttpServletRequestBuilder request) throws Exception {
		return this.mockMvc
			.perform(request.session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	private ResultActions asOfficer(MockHttpServletRequestBuilder request) throws Exception {
		return as(this.officer.session(), request);
	}

	private static String id(ResultActions created) throws Exception {
		return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
				"$.id");
	}

	private ResultActions upload(byte[] content) throws Exception {
		return this.mockMvc.perform(
				multipart(files()).file(new MockMultipartFile("file", "handover-note.pdf", "application/pdf", content))
					.session(this.officer.session())
					.with(csrf()));
	}

	private static byte[] pdf() {
		return ("%PDF-1.7\n% " + UUID.randomUUID() + "\n%%EOF\n").getBytes(StandardCharsets.UTF_8);
	}

	private static DocumentStorageException storageDown() {
		return new DocumentStorageException("Could not reach the storage at http://storage.internal:9000",
				new IllegalStateException("Connection refused"));
	}

	/** A file is on record only if its content was kept: no entry, no history, nothing to download. */
	@Test
	void whenTheStorageFailsDuringAnUploadNothingIsRecorded() throws Exception {
		doThrow(storageDown()).when(this.storage).store(anyString(), any(), anyString());

		upload(pdf()).andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("storage.unavailable"))
			.andExpect(jsonPath("$.requestId").isNotEmpty())
			.andExpect(content().string(not(containsString("storage.internal"))))
			.andExpect(content().string(not(containsString("Connection refused"))));

		asOfficer(get(files())).andExpect(jsonPath("$", empty()));
		asOfficer(get(transfer() + "/" + this.transferId)).andExpect(jsonPath("$.fileCount").value(0));
		asOfficer(get(transfer() + "/" + this.transferId + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("REQUESTED")));
	}

	/** The failed attempt leaves nothing in the way: the same scan goes in once the storage is back. */
	@Test
	void theSameFileCanBeUploadedOnceTheStorageIsBack() throws Exception {
		byte[] scan = pdf();
		doThrow(storageDown()).doCallRealMethod().when(this.storage).store(anyString(), any(), anyString());

		upload(scan).andExpect(status().isServiceUnavailable());
		String fileId = id(upload(scan));

		asOfficer(get(files())).andExpect(jsonPath("$", hasSize(1)));
		asOfficer(get(transfer() + "/" + this.transferId)).andExpect(jsonPath("$.fileCount").value(1));
		asOfficer(get(files() + "/" + fileId + "/content")).andExpect(status().isOk())
			.andExpect(content().bytes(scan));
	}

	@Test
	void whenTheStorageFailsDuringADownloadTheCallerIsToldToTryAgain() throws Exception {
		String fileId = id(upload(pdf()));
		doThrow(storageDown()).when(this.storage).open(anyString());

		asOfficer(get(files() + "/" + fileId + "/content")).andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("storage.unavailable"))
			.andExpect(content().string(not(containsString("storage.internal"))));
	}

}
