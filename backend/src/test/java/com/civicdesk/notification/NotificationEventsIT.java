package com.civicdesk.notification;

import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.JoinedMember;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who is told when something happens to a case, a transfer, an incident, a problem or a request. */
class NotificationEventsIT extends NotificationScenario {

	// --- cases -------------------------------------------------------------------------------

	@Test
	void aNewCaseGoesToTheItOfficersAndItsPeopleHearWhatBecomesOfIt() throws Exception {
		JoinedMember second = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");

		String url = reported(this.staff.session(), "SERVICE_REQUEST", "Cannot print");

		assertThat(kinds(this.officer)).containsExactly("CASE_REPORTED");
		assertThat(kinds(second)).containsExactly("CASE_REPORTED");
		// The administrator may work on cases, but the queue is not their daily work. Whoever
		// reported it needs no telling, and a manager is not told of every case of the department.
		assertThat(kinds(adminSession())).isEmpty();
		assertThat(kinds(this.staff)).isEmpty();
		assertThat(kinds(this.manager)).isEmpty();
		as(this.officer, get(in("/notifications"))).andExpect(jsonPath("$.content[0].subject.type").value("CASE"))
			.andExpect(jsonPath("$.content[0].subject.id").value(url.substring(url.lastIndexOf('/') + 1)))
			.andExpect(jsonPath("$.content[0].subject.reference", startsWith("IT-")))
			.andExpect(jsonPath("$.content[0].message").value("A new case was reported: Cannot print."))
			.andExpect(jsonPath("$.content[0].actor.membershipId").value(this.staff.membershipId().toString()))
			.andExpect(jsonPath("$.content[0].actor.displayName").value("Sunil Fernando"))
			.andExpect(jsonPath("$.content[0].reminder").value(false));

		// The administrator gives it to the second officer.
		asAdmin(put(url + "/assignee").content("{\"membershipId\": \"" + second.membershipId() + "\"}"))
			.andExpect(status().isOk());
		assertThat(kinds(second)).containsExactly("CASE_REPORTED", "CASE_ASSIGNED");
		assertThat(messages(second.session(), "CASE_ASSIGNED")).containsExactly("You were given this case: Cannot print.");

		// Whoever works on it starts: whoever reported it hears, and nobody else.
		move(second.session(), url, "IN_PROGRESS", "\"note\": \"Looking at the driver\"").andExpect(status().isOk());
		assertThat(kinds(this.staff)).containsExactly("CASE_STATUS_CHANGED");
		assertThat(messages(this.staff.session(), "CASE_STATUS_CHANGED"))
			.containsExactly("\"Cannot print\" is now in progress. Looking at the driver.");
		assertThat(kinds(second)).hasSize(2);

		// A comment reaches the other of the two.
		as(this.staff, post(url + "/comments").content("{\"text\": \"It prints again, thank you.\"}"))
			.andExpect(status().isCreated());
		assertThat(kinds(second)).containsExactly("CASE_REPORTED", "CASE_ASSIGNED", "CASE_COMMENTED");
		assertThat(messages(second.session(), "CASE_COMMENTED"))
			.containsExactly("New comment on \"Cannot print\": It prints again, thank you.");
		assertThat(kinds(this.staff)).hasSize(1);
		as(second, post(url + "/comments").content("{\"text\": \"Closing it then.\"}")).andExpect(status().isCreated());
		assertThat(kinds(this.staff)).containsExactly("CASE_STATUS_CHANGED", "CASE_COMMENTED");

		// A third person moves it: both of its people hear.
		move(adminSession(), url, "RESOLVED", "\"resolution\": \"Reinstalled the driver.\"").andExpect(status().isOk());
		assertThat(kinds(this.staff)).containsExactly("CASE_STATUS_CHANGED", "CASE_COMMENTED", "CASE_STATUS_CHANGED");
		assertThat(kinds(second)).containsExactly("CASE_REPORTED", "CASE_ASSIGNED", "CASE_COMMENTED",
				"CASE_STATUS_CHANGED");
		// The first officer heard of the new case and of nothing after it.
		assertThat(kinds(this.officer)).containsExactly("CASE_REPORTED");
	}

	@Test
	void takingACaseOneselfTellsNobodyThatItWasAssigned() throws Exception {
		String url = reported(this.staff.session(), "SERVICE_REQUEST", "No sound");

		move(this.officer.session(), url, "IN_PROGRESS", null).andExpect(status().isOk());

		assertThat(kinds(this.officer)).containsExactly("CASE_REPORTED");
		assertThat(kinds(this.staff)).containsExactly("CASE_STATUS_CHANGED");
	}

	@Test
	void aCaseWaitingForApprovalIsPutBeforeThoseWhoCanApproveIt() throws Exception {
		JoinedMember ofFinance = join(this.a, "Dilani Herath", "DEPARTMENT_MANAGER", this.finance);
		// Reported from Administration, where the staff member is placed.
		String url = reported(this.staff.session(), "EQUIPMENT_REPAIR", "Printer is dead");
		move(this.officer.session(), url, "UNDER_INSPECTION", null).andExpect(status().isOk());

		move(this.officer.session(), url, "AWAITING_APPROVAL", "\"note\": \"Needs a new fuser, about Rs 18,000\"")
			.andExpect(status().isOk());

		// The manager of its department and the administrator can decide; another department's
		// manager could not even open it.
		assertThat(kinds(this.manager)).containsExactly("CASE_APPROVAL_NEEDED");
		assertThat(kinds(adminSession())).containsExactly("CASE_APPROVAL_NEEDED");
		assertThat(kinds(ofFinance)).isEmpty();
		assertThat(messages(this.manager.session(), "CASE_APPROVAL_NEEDED")).containsExactly(
				"\"Printer is dead\" is waiting for an approval decision. Needs a new fuser, about Rs 18,000.");
		assertThat(kinds(this.staff)).containsExactly("CASE_STATUS_CHANGED", "CASE_STATUS_CHANGED");

		as(this.manager, post(url + "/approval").content("{\"approved\": true, \"note\": \"Go ahead.\"}"))
			.andExpect(status().isOk());

		assertThat(kinds(this.officer)).containsExactly("CASE_REPORTED", "CASE_STATUS_CHANGED");
		assertThat(messages(this.officer.session(), "CASE_STATUS_CHANGED"))
			.containsExactly("\"Printer is dead\" is now repairing. Go ahead.");
		assertThat(kinds(this.staff)).hasSize(3);
	}

	// --- transfers ---------------------------------------------------------------------------

	@Test
	void aTransferTellsWhoeverAskedForItAndWhoeverWorksOnItsCase() throws Exception {
		JoinedMember second = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		String caseUrl = reported(this.staff.session(), "EQUIPMENT_REPAIR", "Printer is dead");
		// The second officer takes the case; the first asks for the transfer.
		move(second.session(), caseUrl, "UNDER_INSPECTION", null).andExpect(status().isOk());
		String transfer = in("/transfers/") + id(as(this.officer, post(in("/transfers")).content("""
				{"itemDescription": "HP LaserJet Pro", "reason": "To the vendor for repair",
				 "from": {"locationId": "%s"}, "to": {"place": "Vendor workshop, Colombo"}, "caseId": "%s"}
				""".formatted(this.headOffice, caseUrl.substring(caseUrl.lastIndexOf('/') + 1)))));

		asAdmin(put(transfer + "/dispatch")
			.content("{\"dispatchedOn\": \"%s\", \"handedOverBy\": \"K. Perera\"}".formatted(TODAY)))
			.andExpect(status().isOk());

		assertThat(kinds(this.officer, "TRANSFER_")).containsExactly("TRANSFER_DISPATCHED");
		assertThat(kinds(second, "TRANSFER_")).containsExactly("TRANSFER_DISPATCHED");
		assertThat(messages(this.officer.session(), "TRANSFER_DISPATCHED")).singleElement()
			.asString()
			.contains("HP LaserJet Pro. Dispatched on " + TODAY)
			.contains("to Vendor workshop, Colombo")
			.contains("handed over by K. Perera");
		as(this.officer, get(in("/notifications?size=1")))
			.andExpect(jsonPath("$.content[0].subject.type").value("TRANSFER"))
			.andExpect(jsonPath("$.content[0].subject.reference", startsWith("TR-")));

		// Whoever asked notes the arrival themselves: only the other one has news.
		as(this.officer, put(transfer + "/receipt")
			.content("{\"receivedOn\": \"%s\", \"receivedBy\": \"Vendor front desk\"}".formatted(TODAY)))
			.andExpect(status().isOk());

		assertThat(kinds(this.officer, "TRANSFER_")).containsExactly("TRANSFER_DISPATCHED");
		assertThat(kinds(second, "TRANSFER_")).containsExactly("TRANSFER_DISPATCHED", "TRANSFER_RECEIVED");
		// Whoever reported the case cannot open transfers and is told of none; neither is the
		// administrator, who did the dispatching and has no part in this one otherwise.
		assertThat(kinds(this.staff, "TRANSFER_")).isEmpty();
		assertThat(kinds(adminSession(), "TRANSFER_")).isEmpty();
	}

	// --- incidents ---------------------------------------------------------------------------

	@Test
	void aMajorIncidentIsToldToItStaffAndTheAdministrator() throws Exception {
		JoinedMember second = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		JoinedMember keeper = TestInstitutions.join(this.mockMvc, this.a, "ASSET_MANAGER");

		String url = in("/incidents/") + id(as(this.officer, post(in("/incidents")).content("""
				{"title": "Internet is down at Head Office", "description": "No connection since the morning.",
				 "category": "INTERNET", "severity": "CRITICAL", "major": true}
				""")));

		assertThat(kinds(adminSession())).containsExactly("MAJOR_INCIDENT_DECLARED");
		assertThat(kinds(second)).containsExactly("MAJOR_INCIDENT_DECLARED");
		assertThat(messages(second.session(), "MAJOR_INCIDENT_DECLARED"))
			.containsExactly("Major incident: Internet is down at Head Office. Severity: Critical.");
		// Whoever wrote it down knows. The others see current incidents on their own page and
		// are not written to.
		assertThat(kinds(this.officer)).isEmpty();
		assertThat(kinds(this.staff)).isEmpty();
		assertThat(kinds(this.manager)).isEmpty();
		assertThat(kinds(keeper)).isEmpty();

		move(this.officer.session(), url, "RESOLVED", "\"resolution\": \"The provider replaced the router.\"")
			.andExpect(status().isOk());

		assertThat(kinds(adminSession())).containsExactly("MAJOR_INCIDENT_DECLARED", "MAJOR_INCIDENT_RESOLVED");
		assertThat(messages(adminSession(), "MAJOR_INCIDENT_RESOLVED")).containsExactly(
				"Major incident resolved: Internet is down at Head Office. The provider replaced the router.");
		as(second, get(in("/notifications?size=1"))).andExpect(jsonPath("$.content[0].subject.type").value("INCIDENT"))
			.andExpect(jsonPath("$.content[0].subject.reference", startsWith("INC-")));
	}

	@Test
	void anOrdinaryIncidentTellsNobodyUntilItIsMarkedAsMajor() throws Exception {
		String url = in("/incidents/") + id(as(this.officer, post(in("/incidents")).content("""
				{"title": "Email is slow", "description": "Messages take minutes to arrive.",
				 "category": "EMAIL", "severity": "MEDIUM"}
				""")));
		assertThat(kinds(adminSession())).isEmpty();

		String incident = as(this.officer, get(url)).andReturn().getResponse().getContentAsString();
		as(this.officer, put(url).content("""
				{"title": "Email is slow", "description": "Messages take minutes to arrive.", "category": "EMAIL",
				 "severity": "HIGH", "major": true, "startedAt": "%s", "version": %d}
				""".formatted(JsonPath.<String>read(incident, "$.startedAt"),
				JsonPath.<Integer>read(incident, "$.version"))))
			.andExpect(status().isOk());

		assertThat(kinds(adminSession())).containsExactly("MAJOR_INCIDENT_DECLARED");
		assertThat(messages(adminSession(), "MAJOR_INCIDENT_DECLARED"))
			.containsExactly("Now a major incident: Email is slow. Severity: High.");
	}

	// --- problems ----------------------------------------------------------------------------

	@Test
	void whoeverIsGivenSomethingToDoAboutAProblemIsToldEvenIfTheyCannotOpenIt() throws Exception {
		String problem = in("/problems/") + id(as(this.officer, post(in("/problems")).content("""
				{"title": "Core switch keeps failing", "description": "Third time this quarter.",
				 "category": "NETWORK"}
				""")));
		String action = id(as(this.officer, post(problem + "/actions").content("""
				{"description": "Clear the shelf under the switch.", "assignedTo": "%s", "dueOn": "%s"}
				""".formatted(this.staff.membershipId(), TODAY.plusDays(5)))));

		assertThat(kinds(this.staff)).containsExactly("ACTION_ASSIGNED");
		as(this.staff, get(in("/notifications"))).andExpect(jsonPath("$.content[0].subject.type").value("PROBLEM"))
			.andExpect(jsonPath("$.content[0].subject.reference", startsWith("PRB-")))
			.andExpect(jsonPath("$.content[0].subject.partId").value(action))
			// What is asked and by when, and nothing of the problem but its number.
			.andExpect(jsonPath("$.content[0].message")
				.value("You were asked to do this by " + TODAY.plusDays(5) + ": Clear the shelf under the switch."));
		as(this.staff, get(problem)).andExpect(status().isForbidden());

		// Handing it to somebody else tells them.
		as(this.officer, put(problem + "/actions/" + action).content("""
				{"description": "Clear the shelf under the switch.", "assignedTo": "%s", "dueOn": "%s", "version": 0}
				""".formatted(this.manager.membershipId(), TODAY.plusDays(5))))
			.andExpect(status().isOk());
		assertThat(kinds(this.manager)).containsExactly("ACTION_ASSIGNED");
		assertThat(kinds(this.staff)).hasSize(1);

		// Changing only the day tells nobody again, and neither does giving oneself something.
		as(this.officer, put(problem + "/actions/" + action).content("""
				{"description": "Clear the shelf under the switch.", "assignedTo": "%s", "dueOn": "%s", "version": 1}
				""".formatted(this.manager.membershipId(), TODAY.plusDays(9))))
			.andExpect(status().isOk());
		as(this.officer, post(problem + "/actions").content("""
				{"description": "Order a spare power supply.", "assignedTo": "%s", "dueOn": "%s"}
				""".formatted(this.officer.membershipId(), TODAY.plusDays(5))))
			.andExpect(status().is2xxSuccessful());
		assertThat(kinds(this.manager)).hasSize(1);
		assertThat(kinds(this.officer)).isEmpty();
	}

	// --- procurement -------------------------------------------------------------------------

	@Test
	void aProcurementRequestGoesToWhoeverDecidesItAndItsWriterHearsTheOutcome() throws Exception {
		String url = drafted(this.officer.session(), "Printer for Administration", this.administration);
		assertThat(kinds(this.manager)).isEmpty();

		move(this.officer.session(), url, "SUBMITTED", null).andExpect(status().isOk());

		// The department decides first, so its manager is told and the administrator is not yet.
		assertThat(kinds(this.manager)).containsExactly("PROCUREMENT_SUBMITTED");
		assertThat(messages(this.manager.session(), "PROCUREMENT_SUBMITTED"))
			.containsExactly("\"Printer for Administration\" was handed in and waits for your decision.");
		assertThat(kinds(adminSession())).isEmpty();
		as(this.manager, get(in("/notifications")))
			.andExpect(jsonPath("$.content[0].subject.type").value("PROCUREMENT_REQUEST"))
			.andExpect(jsonPath("$.content[0].subject.reference", startsWith("PR-")));

		as(this.manager, post(url + "/approve").content("{}")).andExpect(status().isOk());

		assertThat(kinds(adminSession())).containsExactly("PROCUREMENT_DEPARTMENT_APPROVED");
		// The writer hears of the final decision, not of the step in between.
		assertThat(kinds(this.officer)).isEmpty();

		asAdmin(post(url + "/approve").content("{}")).andExpect(status().isOk());

		assertThat(kinds(this.officer)).containsExactly("PROCUREMENT_APPROVED");
		assertThat(messages(this.officer.session(), "PROCUREMENT_APPROVED")).containsExactly(
				"\"Printer for Administration\" was approved, to be bought from Metro Office Systems for Rs 24,500.00.");

		// The writer orders it himself; somebody else notes that it arrived.
		as(this.officer, post(url + "/order")
			.content("{\"orderReference\": \"PO/1\", \"orderedOn\": \"%s\"}".formatted(TODAY))).andExpect(status().isOk());
		asAdmin(post(url + "/receipt").content("{\"receivedOn\": \"%s\"}".formatted(TODAY))).andExpect(status().isOk());

		assertThat(kinds(this.officer)).containsExactly("PROCUREMENT_APPROVED", "PROCUREMENT_RECEIVED");
		assertThat(kinds(this.manager)).hasSize(1);
		assertThat(kinds(this.staff)).isEmpty();
	}

	@Test
	void whereTheDepartmentHasNobodyToDecideTheAdministratorsAreToldAndTheWriterHearsOfARefusal() throws Exception {
		JoinedMember second = TestInstitutions.join(this.mockMvc, this.a, "INSTITUTION_ADMIN");
		// Finance has no manager.
		String url = drafted(this.officer.session(), "Scanner for Finance", this.finance);

		move(this.officer.session(), url, "SUBMITTED", null).andExpect(status().isOk());

		assertThat(kinds(adminSession())).containsExactly("PROCUREMENT_SUBMITTED");
		assertThat(kinds(second)).containsExactly("PROCUREMENT_SUBMITTED");
		assertThat(kinds(this.manager)).isEmpty();

		move(adminSession(), url, "DRAFT", "\"note\": \"Say which model.\"").andExpect(status().isOk());
		assertThat(kinds(this.officer)).containsExactly("PROCUREMENT_RETURNED");
		assertThat(messages(this.officer.session(), "PROCUREMENT_RETURNED"))
			.containsExactly("\"Scanner for Finance\" was sent back to be changed: Say which model.");

		move(this.officer.session(), url, "SUBMITTED", null).andExpect(status().isOk());
		// Standing in for the department, the first administrator leaves the final step to
		// whoever else can take it.
		asAdmin(post(url + "/approve").content("{}")).andExpect(status().isOk());
		assertThat(kinds(second)).containsExactly("PROCUREMENT_SUBMITTED", "PROCUREMENT_SUBMITTED",
				"PROCUREMENT_DEPARTMENT_APPROVED");
		assertThat(kinds(adminSession())).containsExactly("PROCUREMENT_SUBMITTED", "PROCUREMENT_SUBMITTED");

		as(second, post(url + "/reject").content("{\"reason\": \"Finance scans at the registry.\"}"))
			.andExpect(status().isOk());
		assertThat(kinds(this.officer)).containsExactly("PROCUREMENT_RETURNED", "PROCUREMENT_REJECTED");
		assertThat(messages(this.officer.session(), "PROCUREMENT_REJECTED"))
			.containsExactly("\"Scanner for Finance\" was rejected: Finance scans at the registry.");
	}

	@Test
	void aManagersOwnRequestGoesPastThemToTheAdministrator() throws Exception {
		String url = drafted(this.manager.session(), "Filing cabinet", this.administration);

		move(this.manager.session(), url, "SUBMITTED", null).andExpect(status().isOk());

		// Its only manager wrote it, so the department has nobody to decide.
		assertThat(kinds(adminSession())).containsExactly("PROCUREMENT_SUBMITTED");
		assertThat(kinds(this.manager)).isEmpty();
	}

}
