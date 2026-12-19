package com.civicdesk.correspondence;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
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
 * What happens to a letter's files when the file storage fails. The storage here is the real
 * one, made to fail at chosen moments.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class LetterFileStorageFailureIT {

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Colombo"));

	@Autowired
	private MockMvc mockMvc;

	@MockitoSpyBean
	private DocumentStorage storage;

	private Institution a;

	private JoinedMember officer;

	private String letterId;

	@BeforeEach
	void anItOfficerWithALetterInTheRegister() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		this.letterId = JsonPath.read(asOfficer(post(letter()).content("""
				{"direction": "INCOMING", "subject": "Request for toner", "letterDate": "%s",
				 "correspondent": "Polonnaruwa Rehabilitation Centre", "receivedOn": "%s"}
				""".formatted(TODAY.minusDays(5), TODAY.minusDays(1)))).andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString(), "$.id");
	}

	private String letter() {
		return "/api/v1/institutions/" + this.a.id() + "/letters";
	}

	private String files() {
		return letter() + "/" + this.letterId + "/files";
	}

	private ResultActions asOfficer(MockHttpServletRequestBuilder request) throws Exception {
		return this.mockMvc
			.perform(request.session(this.officer.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	private ResultActions upload(byte[] content) throws Exception {
		return this.mockMvc
			.perform(multipart(files()).file(new MockMultipartFile("file", "scan.pdf", "application/pdf", content))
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
		byte[] scan = pdf();
		doThrow(storageDown()).when(this.storage).store(anyString(), any(), anyString());

		upload(scan).andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("storage.unavailable"))
			.andExpect(jsonPath("$.requestId").isNotEmpty())
			.andExpect(content().string(not(containsString("storage.internal"))))
			.andExpect(content().string(not(containsString("Connection refused"))));

		asOfficer(get(files())).andExpect(jsonPath("$", empty()));
		asOfficer(get(letter() + "/" + this.letterId)).andExpect(jsonPath("$.fileCount").value(0));
		asOfficer(get(letter() + "/" + this.letterId + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("RECORDED")));
	}

	/** The failed attempt leaves nothing in the way: the same scan goes in once the storage is back. */
	@Test
	void theSameFileCanBeUploadedOnceTheStorageIsBack() throws Exception {
		byte[] scan = pdf();
		doThrow(storageDown()).doCallRealMethod().when(this.storage).store(anyString(), any(), anyString());

		upload(scan).andExpect(status().isServiceUnavailable());
		String fileId = JsonPath.read(
				upload(scan).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");

		asOfficer(get(files())).andExpect(jsonPath("$", hasSize(1)));
		asOfficer(get(files() + "/" + fileId + "/content")).andExpect(status().isOk())
			.andExpect(content().bytes(scan));
	}

	@Test
	void whenTheStorageFailsDuringADownloadTheCallerIsToldToTryAgain() throws Exception {
		String fileId = JsonPath.read(
				upload(pdf()).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
		doThrow(storageDown()).when(this.storage).open(anyString());

		asOfficer(get(files() + "/" + fileId + "/content")).andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("storage.unavailable"))
			.andExpect(content().string(not(containsString("storage.internal"))));
	}

}
