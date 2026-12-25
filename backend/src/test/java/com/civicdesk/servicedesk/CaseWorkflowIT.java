package com.civicdesk.servicedesk;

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
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Assigning cases and moving them through their stages, end to end. The first test is the
 * story the project began with: a broken computer at the Polonnaruwa centre.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class CaseWorkflowIT {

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

	private String cases() {
		return "/api/v1/institutions/" + this.a.id() + "/cases";
	}

	private ResultActions as(MockHttpSession session, MockHttpServletRequestBuilder request) throws Exception {
		return this.mockMvc.perform(request.session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	private String report(MockHttpSession session, String type) throws Exception {
		String response = as(session, post(cases()).content("""
				{"type": "%s", "category": "COMPUTER", "title": "Desktop computer will not start",
				 "description": "No power light.", "equipmentDescription": "Dell OptiPlex desktop"}
				""".formatted(type))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(response, "$.id");
	}

	private ResultActions move(MockHttpSession session, String caseId, String status, String extra) throws Exception {
		return as(session, post(cases() + "/" + caseId + "/status")
			.content("{\"status\": \"%s\"%s}".formatted(status, (extra != null) ? ", " + extra : "")));
	}

	private ResultActions move(String caseId, String status) throws Exception {
		return move(this.officer.session(), caseId, status, null);
	}

	/** Takes a case through the given stages as the IT officer, expecting each move to work. */
	private void advance(String caseId, String... stages) throws Exception {
		for (String stage : stages) {
			move(caseId, stage).andExpect(status().isOk()).andExpect(jsonPath("$.status").value(stage));
		}
	}

	private ResultActions decide(MockHttpSession session, String caseId, boolean approved, String note)
			throws Exception {
		return as(session, post(cases() + "/" + caseId + "/approval").content("{\"approved\": %s%s}".formatted(approved,
				(note != null) ? ", \"note\": \"" + note + "\"" : "")));
	}

	private ResultActions assign(MockHttpSession session, String caseId, UUID membershipId) throws Exception {
		return as(session, put(cases() + "/" + caseId + "/assignee")
			.content("{\"membershipId\": %s}".formatted((membershipId != null) ? "\"" + membershipId + "\"" : "null")));
	}

	private List<Map<String, Object>> history(String caseId) {
		return TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> this.jdbcTemplate.queryForList("""
				SELECT activity_type, actor, from_status, to_status, from_assignee, to_assignee, note
				  FROM service_case_activity
				 WHERE case_id = ?
				 ORDER BY occurred_at, id
				""", UUID.fromString(caseId)));
	}

	// --- the Polonnaruwa repair -------------------------------------------------------------

	@Test
	void aBrokenComputerIsFollowedFromTheReportToItsReturn() throws Exception {
		JoinedMember manager = TestInstitutions.join(this.mockMvc, this.a, "INSTITUTION_ADMIN");
		String caseId = report(this.staff.session(), "EQUIPMENT_REPAIR");

		// Head Office prepares the official letter asking for the computer to be sent in.
		move(this.officer.session(), caseId, "LETTER_PREPARED", "\"note\": \"Letter BOR/IT/2026/118 dated 19 November\"")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("LETTER_PREPARED"))
			// Whoever takes a case out of the queue becomes responsible for it.
			.andExpect(jsonPath("$.assignedTo.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.nextStatuses", containsInAnyOrder("AWAITING_TRANSFER", "CANCELLED")));
		advance(caseId, "AWAITING_TRANSFER", "DISPATCHED", "RECEIVED", "UNDER_INSPECTION", "AWAITING_APPROVAL");

		// The repair needs approval. IT staff cannot wave it through themselves.
		move(caseId, "REPAIRING").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.awaiting-approval"));
		decide(this.officer.session(), caseId, true, null).andExpect(status().isForbidden());
		decide(manager.session(), caseId, true, "Quotation of Rs. 18,500 accepted").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("REPAIRING"));

		// The computer was sent away, so the case cannot be closed until it is back.
		move(this.officer.session(), caseId, "CLOSED", "\"resolution\": \"Power supply replaced.\"")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.invalid-status-transition"));
		advance(caseId, "RETURNED");
		move(caseId, "CLOSED").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.resolution-required"));
		move(this.officer.session(), caseId, "CLOSED", "\"resolution\": \"Power supply replaced. Returned to the centre.\"")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CLOSED"))
			.andExpect(jsonPath("$.resolution").value("Power supply replaced. Returned to the centre."))
			.andExpect(jsonPath("$.closedAt").isNotEmpty())
			.andExpect(jsonPath("$.nextStatuses", empty()));

		// The whole journey is on record, in order, with who did each step.
		List<Map<String, Object>> history = history(caseId);
		assertThat(history).extracting((entry) -> entry.get("activity_type") + ":" + entry.get("to_status"))
			.containsExactly("REPORTED:REPORTED", "ASSIGNED:null", "STATUS_CHANGED:LETTER_PREPARED",
					"STATUS_CHANGED:AWAITING_TRANSFER", "STATUS_CHANGED:DISPATCHED", "STATUS_CHANGED:RECEIVED",
					"STATUS_CHANGED:UNDER_INSPECTION", "STATUS_CHANGED:AWAITING_APPROVAL", "STATUS_CHANGED:REPAIRING",
					"STATUS_CHANGED:RETURNED", "STATUS_CHANGED:CLOSED");
		assertThat(history.get(0)).containsEntry("actor", this.staff.membershipId());
		assertThat(history.get(2)).containsEntry("actor", this.officer.membershipId())
			.containsEntry("from_status", "REPORTED")
			.containsEntry("note", "Letter BOR/IT/2026/118 dated 19 November");
		assertThat(history.get(8)).containsEntry("actor", manager.membershipId())
			.containsEntry("note", "Quotation of Rs. 18,500 accepted");
		assertThat(history.get(10)).containsEntry("note", "Power supply replaced. Returned to the centre.");

		// And the person who reported it can see how it ended.
		as(this.staff.session(), get(cases() + "/" + caseId)).andExpect(jsonPath("$.status").value("CLOSED"))
			.andExpect(jsonPath("$.resolution").value("Power supply replaced. Returned to the centre."));
	}

	// --- repairs: the rules that follow the equipment -----------------------------------------

	@Test
	void aRepairDoneOnSiteSkipsTheTransferStages() throws Exception {
		String caseId = report(this.staff.session(), "EQUIPMENT_REPAIR");

		advance(caseId, "UNDER_INSPECTION", "REPAIRING");
		// The equipment never left, so there is nothing to return.
		move(caseId, "RETURNED").andExpect(status().isConflict());
		move(this.officer.session(), caseId, "CLOSED", "\"resolution\": \"Loose power cable refitted.\"")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CLOSED"));
	}

	/** Blueprint rule: equipment cannot be received before it is dispatched. */
	@Test
	void equipmentCannotBeReceivedBeforeItIsDispatched() throws Exception {
		String caseId = report(this.staff.session(), "EQUIPMENT_REPAIR");

		move(caseId, "RECEIVED").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.invalid-status-transition"));
		advance(caseId, "LETTER_PREPARED", "AWAITING_TRANSFER");
		move(caseId, "RECEIVED").andExpect(status().isConflict());
		advance(caseId, "DISPATCHED", "RECEIVED");
	}

	@Test
	void aRepairNeverMovesBackwardsAndCannotBeCancelledOnceTheEquipmentHasLeft() throws Exception {
		String caseId = report(this.staff.session(), "EQUIPMENT_REPAIR");
		advance(caseId, "LETTER_PREPARED", "AWAITING_TRANSFER", "DISPATCHED");

		for (String backwards : new String[] { "REPORTED", "LETTER_PREPARED", "AWAITING_TRANSFER", "DISPATCHED" }) {
			move(caseId, backwards).andExpect(status().isConflict());
		}
		move(this.officer.session(), caseId, "CANCELLED", "\"note\": \"No longer needed\"")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.invalid-status-transition"));
		// A stage that belongs to the other kind of case.
		move(caseId, "IN_PROGRESS").andExpect(status().isConflict());

		as(this.officer.session(), get(cases() + "/" + caseId)).andExpect(jsonPath("$.status").value("DISPATCHED"))
			.andExpect(jsonPath("$.nextStatuses", contains("RECEIVED")));
	}

	// --- approval ---------------------------------------------------------------------------

	@Test
	void refusingApprovalSendsDispatchedEquipmentBackAndClosesACaseWhoseEquipmentNeverLeft() throws Exception {
		MockHttpSession admin = this.a.administrator().session();
		String sentAway = report(this.staff.session(), "EQUIPMENT_REPAIR");
		advance(sentAway, "LETTER_PREPARED", "AWAITING_TRANSFER", "DISPATCHED", "RECEIVED", "UNDER_INSPECTION",
				"AWAITING_APPROVAL");
		String onSite = report(this.staff.session(), "EQUIPMENT_REPAIR");
		advance(onSite, "UNDER_INSPECTION", "AWAITING_APPROVAL");

		// A refusal has to be explained.
		decide(admin, sentAway, false, null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.reason-required"));

		decide(admin, sentAway, false, "Repair costs more than a replacement").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RETURNED"))
			.andExpect(jsonPath("$.nextStatuses", contains("CLOSED")));
		decide(admin, onSite, false, "Repair costs more than a replacement").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CLOSED"))
			.andExpect(jsonPath("$.resolution").value("Approval refused: Repair costs more than a replacement"))
			.andExpect(jsonPath("$.closedAt").isNotEmpty());

		// A decision can only be made once, and only while the case is waiting for one.
		decide(admin, onSite, true, null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.not-awaiting-approval"));
	}

	/** Blueprint rule: a user without permission cannot approve a request. */
	@Test
	void onlySomeoneWhoMayApproveAndCanSeeTheCaseDecidesIt() throws Exception {
		String finance = JsonPath.read(as(this.a.administrator().session(),
				post("/api/v1/institutions/" + this.a.id() + "/departments")
					.content("{\"code\": \"FIN\", \"name\": \"Finance\"}"))
			.andReturn()
			.getResponse()
			.getContentAsString(), "$.id");
		JoinedMember financeManager = placed(TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER"), finance,
				"DEPARTMENT_MANAGER");
		JoinedMember otherManager = TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER");
		JoinedMember financeStaff = placed(TestInstitutions.join(this.mockMvc, this.a, "STAFF"), finance, "STAFF");
		String caseId = report(financeStaff.session(), "EQUIPMENT_REPAIR");
		advance(caseId, "UNDER_INSPECTION", "AWAITING_APPROVAL");

		// The reporter and IT staff may not approve at all.
		decide(financeStaff.session(), caseId, true, null).andExpect(status().isForbidden());
		decide(this.officer.session(), caseId, true, null).andExpect(status().isForbidden());
		// A manager of another department may approve, but cannot see this case.
		decide(otherManager.session(), caseId, true, null).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("case.not-found"));
		as(this.officer.session(), get(cases() + "/" + caseId))
			.andExpect(jsonPath("$.status").value("AWAITING_APPROVAL"));

		// The manager of the case's own department decides it.
		decide(financeManager.session(), caseId, true, "Approved").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("REPAIRING"));
		// Approving is all a manager may do: the rest of the work belongs to IT staff.
		move(financeManager.session(), caseId, "CLOSED", "\"resolution\": \"Done\"").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("case.change-not-allowed"));
	}

	private JoinedMember placed(JoinedMember member, String departmentId, String role) throws Exception {
		as(this.a.administrator().session(),
				put("/api/v1/institutions/" + this.a.id() + "/members/" + member.membershipId())
					.content("{\"roles\": [\"%s\"], \"departmentId\": \"%s\"}".formatted(role, departmentId)))
			.andExpect(status().isOk());
		return member;
	}

	// --- service requests -------------------------------------------------------------------

	@Test
	void aServiceRequestCanPauseResumeAndBeTakenUpAgainBeforeItIsClosed() throws Exception {
		String caseId = report(this.staff.session(), "SERVICE_REQUEST");

		// It has to be picked up before it can be resolved.
		move(this.officer.session(), caseId, "RESOLVED", "\"resolution\": \"Done\"").andExpect(status().isConflict());
		advance(caseId, "IN_PROGRESS", "WAITING", "IN_PROGRESS");
		move(caseId, "RESOLVED").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.resolution-required"));
		move(this.officer.session(), caseId, "RESOLVED", "\"resolution\": \"Reinstalled the driver.\"")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.resolution").value("Reinstalled the driver."))
			.andExpect(jsonPath("$.closedAt").doesNotExist())
			.andExpect(jsonPath("$.nextStatuses", containsInAnyOrder("CLOSED", "IN_PROGRESS")));

		// The fix did not hold: back to work, and the old account no longer stands.
		move(this.officer.session(), caseId, "IN_PROGRESS", "\"note\": \"Fault came back\"").andExpect(status().isOk())
			.andExpect(jsonPath("$.resolution").doesNotExist());
		move(this.officer.session(), caseId, "RESOLVED", "\"resolution\": \"Replaced the printer cable.\"")
			.andExpect(status().isOk());
		// The account given when resolving is enough to close.
		advance(caseId, "CLOSED");

		// Nothing more can happen to it.
		move(caseId, "IN_PROGRESS").andExpect(status().isConflict());
		assign(this.officer.session(), caseId, this.officer.membershipId()).andExpect(status().isOk());
		assign(this.officer.session(), caseId, null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.finished"));
		// The first account of what was done is still in the history.
		assertThat(history(caseId)).extracting((entry) -> entry.get("note"))
			.contains("Reinstalled the driver.", "Fault came back", "Replaced the printer cable.");
	}

	@Test
	void theListCanLeaveOutTheCasesThatAreFinished() throws Exception {
		String waitingToStart = report(this.staff.session(), "SERVICE_REQUEST");
		String resolved = report(this.staff.session(), "SERVICE_REQUEST");
		String closed = report(this.staff.session(), "SERVICE_REQUEST");
		String withdrawn = report(this.staff.session(), "SERVICE_REQUEST");
		String repair = report(this.staff.session(), "EQUIPMENT_REPAIR");
		advance(resolved, "IN_PROGRESS");
		move(this.officer.session(), resolved, "RESOLVED", "\"resolution\": \"Reset the password.\"")
			.andExpect(status().isOk());
		advance(closed, "IN_PROGRESS");
		move(this.officer.session(), closed, "RESOLVED", "\"resolution\": \"Replaced the cable.\"")
			.andExpect(status().isOk());
		advance(closed, "CLOSED");
		move(this.staff.session(), withdrawn, "CANCELLED", "\"note\": \"It works again\"").andExpect(status().isOk());
		advance(repair, "UNDER_INSPECTION");

		// A resolved case is still open: it is waiting to be confirmed and closed.
		as(this.officer.session(), get(cases()).param("open", "true"))
			.andExpect(jsonPath("$.content[*].id", containsInAnyOrder(waitingToStart, resolved, repair)))
			.andExpect(jsonPath("$.page.totalElements").value(3));
		// Without it, and with open=false, nothing is left out.
		as(this.officer.session(), get(cases())).andExpect(jsonPath("$.page.totalElements").value(5));
		as(this.officer.session(), get(cases()).param("open", "false"))
			.andExpect(jsonPath("$.page.totalElements").value(5));
		// It narrows together with the other filters, and only within what the reader may see.
		as(this.officer.session(), get(cases()).param("open", "true").param("type", "EQUIPMENT_REPAIR"))
			.andExpect(jsonPath("$.content[*].id", contains(repair)));
		as(this.officer.session(), get(cases()).param("open", "true").param("unassigned", "true"))
			.andExpect(jsonPath("$.content[*].id", contains(waitingToStart)));
		as(this.officer.session(), get(cases()).param("open", "true").param("status", "CLOSED"))
			.andExpect(jsonPath("$.content", empty()));
		as(this.staff.session(), get(cases()).param("open", "true").param("mine", "true"))
			.andExpect(jsonPath("$.page.totalElements").value(3));
		JoinedMember colleague = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		as(colleague.session(), get(cases()).param("open", "true")).andExpect(jsonPath("$.content", empty()));
	}

	// --- who may move a case ----------------------------------------------------------------

	@Test
	void staffCanWithdrawTheirOwnCaseWhileNobodyHasStartedOnItAndNothingElse() throws Exception {
		JoinedMember colleague = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		String caseId = report(this.staff.session(), "SERVICE_REQUEST");

		// Moving a case forward is for IT staff.
		move(this.staff.session(), caseId, "IN_PROGRESS", null).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("case.change-not-allowed"));
		assign(this.staff.session(), caseId, this.staff.membershipId()).andExpect(status().isForbidden());
		// A colleague cannot see it, so cannot withdraw it for them.
		move(colleague.session(), caseId, "CANCELLED", "\"note\": \"Not mine\"").andExpect(status().isNotFound());
		// Withdrawing needs a reason.
		move(this.staff.session(), caseId, "CANCELLED", null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.reason-required"));

		move(this.staff.session(), caseId, "CANCELLED", "\"note\": \"It started working again\"")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CANCELLED"))
			// Withdrawing a case does not make the reporter responsible for it.
			.andExpect(jsonPath("$.assignedTo").doesNotExist());

		// Once IT staff have started, the reporter can no longer withdraw it.
		String started = report(this.staff.session(), "SERVICE_REQUEST");
		advance(started, "IN_PROGRESS");
		move(this.staff.session(), started, "CANCELLED", "\"note\": \"Never mind\"").andExpect(status().isForbidden());
	}

	// --- assignment -------------------------------------------------------------------------

	@Test
	void casesAreGivenToItStaffAndEveryHandoverIsRecorded() throws Exception {
		JoinedMember secondOfficer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		String caseId = report(this.staff.session(), "SERVICE_REQUEST");
		String other = report(this.staff.session(), "SERVICE_REQUEST");

		as(this.officer.session(), get(cases()).param("unassigned", "true")).andExpect(jsonPath("$.content", hasSize(2)));

		assign(this.officer.session(), caseId, secondOfficer.membershipId()).andExpect(status().isOk())
			.andExpect(jsonPath("$.assignedTo.membershipId").value(secondOfficer.membershipId().toString()))
			.andExpect(jsonPath("$.assignedTo.displayName").value("Invited Person"))
			.andExpect(jsonPath("$.status").value("REPORTED"));
		// Giving it to the person who already has it changes nothing and records nothing.
		assign(this.officer.session(), caseId, secondOfficer.membershipId()).andExpect(status().isOk());
		// A case that was given to someone stays theirs when another officer moves it.
		advance(caseId, "IN_PROGRESS");
		as(this.officer.session(), get(cases() + "/" + caseId))
			.andExpect(jsonPath("$.assignedTo.membershipId").value(secondOfficer.membershipId().toString()));
		assign(secondOfficer.session(), caseId, this.officer.membershipId()).andExpect(status().isOk());
		assign(this.officer.session(), caseId, null).andExpect(status().isOk())
			.andExpect(jsonPath("$.assignedTo").doesNotExist());

		assertThat(history(caseId)).filteredOn((entry) -> "ASSIGNED".equals(entry.get("activity_type")))
			.extracting((entry) -> entry.get("from_assignee") + " -> " + entry.get("to_assignee"))
			.containsExactly("null -> " + secondOfficer.membershipId(),
					secondOfficer.membershipId() + " -> " + this.officer.membershipId(),
					this.officer.membershipId() + " -> null");

		assign(this.officer.session(), other, secondOfficer.membershipId()).andExpect(status().isOk());
		as(this.officer.session(), get(cases()).param("assignedTo", secondOfficer.membershipId().toString()))
			.andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].id").value(other));
		as(this.officer.session(), get(cases()).param("unassigned", "true"))
			.andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].id").value(caseId));
	}

	@Test
	void aCaseCanOnlyBeGivenToAWorkingMemberOfItStaffOfTheSameInstitution() throws Exception {
		Institution b = TestInstitutions.createActive(this.mockMvc);
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, b, "IT_OFFICER");
		JoinedMember suspended = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		as(this.a.administrator().session(),
				post("/api/v1/institutions/" + this.a.id() + "/members/" + suspended.membershipId() + "/suspend"))
			.andExpect(status().isOk());
		String caseId = report(this.staff.session(), "SERVICE_REQUEST");

		assign(this.officer.session(), caseId, this.staff.membershipId()).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.assignee-not-eligible"));
		assign(this.officer.session(), caseId, suspended.membershipId()).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("case.assignee-not-eligible"));
		// An officer of another institution does not exist as far as this one can tell.
		assign(this.officer.session(), caseId, officerOfB.membershipId()).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("membership.not-found"));
		assign(this.officer.session(), caseId, UUID.randomUUID()).andExpect(status().isNotFound());

		as(this.officer.session(), get(cases() + "/" + caseId)).andExpect(jsonPath("$.assignedTo").doesNotExist());
		// The database refuses it too, even for SQL that skips the application's check.
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update("UPDATE service_case SET assigned_to = ? WHERE id = ?",
							officerOfB.membershipId(), UUID.fromString(caseId))))
			.rootCause()
			.hasMessageContaining("fk_service_case_assigned_to");
	}

}
