package com.civicdesk.audit;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockMultipartFile;

import static com.civicdesk.TestCsrf.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What is done to the institution's records reaches its audit log: every entry in a record's
 * own history, and what leaves the application as a file.
 */
class AuditRecordsIT extends AuditScenario {

	private String letter() throws Exception {
		return id(as(this.officer, post(in("/letters")).content("""
				{"direction": "INCOMING", "referenceNumber": "PRC/ADM/2026/45", "subject": "Request for a printer",
				 "letterDate": "%s", "correspondent": "Polonnaruwa Rehabilitation Centre", "receivedOn": "%s"}
				""".formatted(TODAY.minusDays(5), TODAY.minusDays(1)))));
	}

	private String attach(String letterId) throws Exception {
		byte[] pdf = ("%PDF-1.7\n% scan " + UUID.randomUUID() + "\n%%EOF\n").getBytes(StandardCharsets.UTF_8);
		return id(this.mockMvc.perform(multipart(in("/letters/" + letterId + "/files"))
			.file(new MockMultipartFile("file", "scan.pdf", "application/pdf", pdf))
			.session(this.officer.session())
			.with(csrf())));
	}

	@Test
	void everythingDoneToACaseIsInTheLogInTheOrderItWasDone() throws Exception {
		String caseId = reported("Excel will not open");
		asAdmin(put(in("/cases/" + caseId + "/assignee"))
			.content("{\"membershipId\": \"" + this.officer.membershipId() + "\"}")).andExpect(status().isOk());
		move(this.officer.session(), caseId, "IN_PROGRESS", "\"note\": \"Looking at it now\"");
		as(this.staff, post(in("/cases/" + caseId + "/comments")).content("{\"text\": \"Thank you\"}"))
			.andExpect(status().isCreated());

		assertThat(logged("subjectId=" + caseId, "summary")).containsExactly("Reported",
				"Assigned: from nobody to Nimal Silva", "Status changed: Reported to In progress. Looking at it now",
				"Comment: Thank you");
		log("subjectId=" + caseId).andExpect(jsonPath("$.content[0].area").value("CASE"))
			.andExpect(jsonPath("$.content[0].action").value("REPORTED"))
			.andExpect(jsonPath("$.content[0].subject.reference", matchesPattern("IT-\\d{4}-\\d{4}")))
			.andExpect(jsonPath("$.content[0].actor.displayName").value("Sunil Fernando"))
			.andExpect(jsonPath("$.content[1].actor.membershipId").value(this.admin.toString()))
			.andExpect(jsonPath("$.content[2].actor.displayName").value("Nimal Silva"))
			.andExpect(jsonPath("$.content[2].action").value("STATUS_CHANGED"));
	}

	@Test
	void everyKindOfRecordWritesToTheLog() throws Exception {
		letter();
		as(this.officer, post(in("/assets")).content("""
				{"category": "PRINTER", "description": "A printer", "locationId": "%s"}
				""".formatted(this.headOffice))).andExpect(status().isCreated());
		as(this.officer, post(in("/transfers")).content("""
				{"itemDescription": "Dell monitor", "reason": "To the vendor", "from": {"locationId": "%s"},
				 "to": {"place": "Vendor workshop, Colombo"}}
				""".formatted(this.headOffice))).andExpect(status().isCreated());
		as(this.officer, post(in("/incidents")).content("""
				{"title": "Internet is down", "description": "No connection.", "category": "NETWORK",
				 "severity": "CRITICAL", "major": true}
				""")).andExpect(status().isCreated());
		as(this.officer, post(in("/problems")).content("""
				{"title": "The line keeps dropping", "description": "Three times since October.", "category": "NETWORK"}
				""")).andExpect(status().isCreated());
		as(this.officer, post(in("/procurement-requests")).content("""
				{"kind": "EQUIPMENT", "title": "A scanner", "justification": "Needed for the work of the department.",
				 "departmentId": "%s",
				 "items": [{"description": "Scanner", "quantity": 1, "estimatedUnitPrice": 25000}]}
				""".formatted(this.administration))).andExpect(status().isCreated());

		String byOfficer = "actor=" + this.officer.membershipId();
		assertThat(logged(byOfficer, "area")).contains("LETTER", "ASSET", "TRANSFER", "INCIDENT", "PROBLEM",
				"PROCUREMENT");
		// Each line names its record the way people quote it.
		List<String> references = logged(byOfficer + "&action=RECORDED", "subject.reference");
		assertThat(references).isNotEmpty().doesNotContainNull();
		log(byOfficer + "&area=PROCUREMENT")
			.andExpect(jsonPath("$.content[0].subject.reference", matchesPattern("PR-\\d{4}-\\d{4}")))
			.andExpect(jsonPath("$.content[0].areaLabel").value("Procurement"));
	}

	@Test
	void takingAFileIsWrittenDownAndSoIsWhoTookIt() throws Exception {
		String letterId = letter();
		String fileId = attach(letterId);
		String content = in("/letters/" + letterId + "/files/" + fileId + "/content");

		asAdmin(get(content)).andExpect(status().isOk());

		assertThat(logged("subjectId=" + letterId, "action")).endsWith("FILE_ADDED", "FILE_DOWNLOADED");
		log("subjectId=" + letterId + "&action=FILE_DOWNLOADED")
			.andExpect(jsonPath("$.content[0].summary").value("File downloaded: scan.pdf"))
			.andExpect(jsonPath("$.content[0].area").value("LETTER"))
			.andExpect(jsonPath("$.content[0].actor.membershipId").value(this.admin.toString()))
			.andExpect(jsonPath("$.content[0].subject.reference", matchesPattern("[A-Z]+-\\d{4}-\\d{4}")));
	}

	@Test
	void aFileThatWasNotHandedOverLeavesNoLine() throws Exception {
		String letterId = letter();
		String fileId = attach(letterId);
		long before = linesInLog();

		// Staff may not see letters; a file that does not exist cannot be taken.
		as(this.staff, get(in("/letters/" + letterId + "/files/" + fileId + "/content")))
			.andExpect(status().isForbidden());
		asAdmin(get(in("/letters/" + letterId + "/files/" + UUID.randomUUID() + "/content")))
			.andExpect(status().isNotFound());

		assertThat(linesInLog()).isEqualTo(before);
	}

	@Test
	void aReportTakenAsAFileIsWrittenDownButReadingItOnScreenIsNot() throws Exception {
		as(this.officer, get(in("/reports/cases"))).andExpect(status().isOk());
		assertThat(logged("area=REPORT", "action")).isEmpty();

		as(this.officer, get(in("/reports/cases.csv?departmentId=" + this.administration))).andExpect(status().isOk());

		log("area=REPORT").andExpect(jsonPath("$.content.length()").value(1))
			.andExpect(jsonPath("$.content[0].action").value("REPORT_DOWNLOADED"))
			.andExpect(jsonPath("$.content[0].summary", startsWith("Report downloaded: cases, Administration, ")))
			.andExpect(jsonPath("$.content[0].subject.id").value(nullValue()))
			.andExpect(jsonPath("$.content[0].subject.reference").value("cases"))
			.andExpect(jsonPath("$.content[0].actor.displayName").value("Nimal Silva"));
	}

	@Test
	void whatWasRefusedLeavesNoLine() throws Exception {
		String caseId = reported("Excel will not open");
		long before = linesInLog();

		// A case cannot be closed straight away, and staff cannot move it at all.
		as(this.officer, post(in("/cases/" + caseId + "/status")).content("{\"status\": \"CLOSED\"}"))
			.andExpect(status().is4xxClientError());
		as(this.staff, post(in("/cases/" + caseId + "/status")).content("{\"status\": \"IN_PROGRESS\"}"))
			.andExpect(status().isForbidden());

		assertThat(linesInLog()).isEqualTo(before);
	}

}
