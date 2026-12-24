package com.civicdesk.procurement;

import java.util.UUID;

import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.JoinedMember;
import com.civicdesk.TestScans;
import com.civicdesk.TestSessions;
import com.jayway.jsonpath.JsonPath;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import static com.civicdesk.TestCsrf.csrf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Approving and rejecting procurement requests end to end: the two steps and who takes each,
 * that nobody decides what they asked for themselves, what the final approval needs and what
 * it fixes, rejecting and sending back, what the case is told, and that the database holds the
 * same rules.
 */
class ProcurementApprovalIT extends ProcurementProgressScenario {

	// --- the two steps ----------------------------------------------------------------------

	@Test
	void aRequestIsApprovedByItsDepartmentAndThenByTheInstitution() throws Exception {
		String url = handedIn("Replacement printer");

		// Each reader is told whether the request waits for them.
		asManager(get(url)).andExpect(jsonPath("$.status").value("SUBMITTED"))
			.andExpect(jsonPath("$.canDecide").value(true))
			.andExpect(jsonPath("$.nextStatuses", contains("DRAFT", "DEPARTMENT_APPROVED", "REJECTED", "CANCELLED")));
		asOfficer(get(url)).andExpect(jsonPath("$.canDecide").value(false));
		asAdmin(get(url)).andExpect(jsonPath("$.canDecide").value(false));

		// The department comes first: the administrator cannot go ahead of its manager.
		approve(admin(), url, null).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.department-decides-first"));

		approve(this.manager.session(), url, "  We print 400 pages a day.  ").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DEPARTMENT_APPROVED"))
			.andExpect(jsonPath("$.departmentApproval.by.displayName").value("Chandra Bandara"))
			.andExpect(jsonPath("$.departmentApproval.at", notNullValue()))
			.andExpect(jsonPath("$.departmentApproval.note").value("We print 400 pages a day."))
			.andExpect(jsonPath("$.approval").doesNotExist())
			.andExpect(jsonPath("$.canDecide").value(false))
			.andExpect(jsonPath("$.version").value(2));

		// The final step is not the department's.
		approve(this.manager.session(), url, null).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.decision-not-allowed"));
		asAdmin(get(url)).andExpect(jsonPath("$.canDecide").value(true));

		approve(admin(), url, null).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("APPROVED"))
			.andExpect(jsonPath("$.approval.by.membershipId").value(adminMembership().toString()))
			.andExpect(jsonPath("$.approval.at", notNullValue()))
			.andExpect(jsonPath("$.approval.note").doesNotExist())
			.andExpect(jsonPath("$.approval.supplier").value("Lanka Computers"))
			.andExpect(jsonPath("$.approval.amount").value(82000.00))
			.andExpect(jsonPath("$.approval.quotationId", notNullValue()))
			.andExpect(jsonPath("$.nextStatuses", contains("ORDERED", "CANCELLED")))
			.andExpect(jsonPath("$.canDecide").value(false));

		// Approved once is approved.
		approve(admin(), url, null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.invalid-status-transition"));

		asOfficer(get(url + "/timeline")).andExpect(jsonPath("$.content[*].toStatus",
				hasItems("DRAFT", "SUBMITTED", "DEPARTMENT_APPROVED", "APPROVED")))
			.andExpect(jsonPath("$.content[-2].fromStatus").value("SUBMITTED"))
			.andExpect(jsonPath("$.content[-2].note").value("We print 400 pages a day."))
			.andExpect(jsonPath("$.content[-1].fromStatus").value("DEPARTMENT_APPROVED"))
			.andExpect(jsonPath("$.content[-1].note").value("On the quotation from Lanka Computers, Rs 82,000.00"));
	}

	@Test
	void nobodyDecidesARequestTheyAskedForThemselves() throws Exception {
		// The manager asks for her own department. She is its only manager, so the administrator
		// takes the department's step in her place, and may then take the final one as well.
		String hers = drafted(this.manager.session(), "Two UPS units", null, ONE_ITEM, null);
		recommend(this.manager.session(), quoted(this.manager.session(), hers, "Metro Office Systems", "37000", null),
				null)
			.andExpect(status().isOk());
		move(this.manager.session(), hers, "SUBMITTED", null).andExpect(status().isOk());

		asManager(get(hers)).andExpect(jsonPath("$.canDecide").value(false));
		approve(this.manager.session(), hers, null).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.own-request"));
		reject(this.manager.session(), hers, "Changed my mind").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.own-request"));
		asAdmin(get(hers)).andExpect(jsonPath("$.canDecide").value(true));
		approve(admin(), hers, null).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DEPARTMENT_APPROVED"));
		approve(admin(), hers, null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));

		// With a second manager in the department, it is that manager's step again.
		JoinedMember deputy = join(this.a, "Dilani Herath", "DEPARTMENT_MANAGER", this.administration);
		String again = drafted(this.manager.session(), "A scanner", null, ONE_ITEM, null);
		move(this.manager.session(), again, "SUBMITTED", null).andExpect(status().isOk());
		approve(admin(), again, null).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.department-decides-first"));
		approve(deputy.session(), again, null).andExpect(status().isOk())
			.andExpect(jsonPath("$.departmentApproval.by.displayName").value("Dilani Herath"));
	}

	@Test
	void anAdministratorsOwnRequestNeedsAnotherAdministrator() throws Exception {
		// Finance has nobody who could approve for it, so both steps fall to administrators, and
		// neither to the one who asked.
		String own = drafted(admin(), "Accounting software", this.finance, ONE_ITEM, null);
		recommend(admin(), quoted(admin(), own, "Softlogic", "150000", null), null).andExpect(status().isOk());
		move(admin(), own, "SUBMITTED", null).andExpect(status().isOk());

		asAdmin(get(own)).andExpect(jsonPath("$.canDecide").value(false));
		approve(admin(), own, null).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.own-request"));
		// Those who look after procurement do not decide, and neither does another department.
		approve(this.officer.session(), own, null).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.forbidden"));
		approve(this.manager.session(), own, null).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("procurement.not-found"));

		JoinedMember second = TestInstitutions.join(this.mockMvc, this.a, "INSTITUTION_ADMIN");
		as(second.session(), get(own)).andExpect(jsonPath("$.canDecide").value(true));
		approve(second.session(), own, "Standing in for the department").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DEPARTMENT_APPROVED"));
		approve(admin(), own, null).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.own-request"));
		approve(second.session(), own, null).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("APPROVED"))
			.andExpect(jsonPath("$.requestedBy.membershipId").value(adminMembership().toString()))
			.andExpect(jsonPath("$.approval.by.membershipId").value(second.membershipId().toString()));
	}

	// --- what the final approval needs, and what it fixes -----------------------------------

	@Test
	void theFinalApprovalIsGivenOnAQuotationThatStillStands() throws Exception {
		String url = drafted(this.officer.session(), "Replacement printer", this.administration, ONE_ITEM, null);
		String lanka = quoted(this.officer.session(), url, "Lanka Computers", "82000",
				"\"validUntil\": \"%s\"".formatted(TODAY.minusDays(1)));
		move(this.officer.session(), url, "SUBMITTED", null).andExpect(status().isOk());
		// The department agrees to the need; the quotation is the final step's business.
		approve(this.manager.session(), url, null).andExpect(status().isOk());

		approve(admin(), url, null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.recommendation-required"));

		recommend(this.officer.session(), lanka, null).andExpect(status().isOk());
		approve(admin(), url, null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.quotation-expired"))
			.andExpect(jsonPath("$.detail", containsString("Lanka Computers")));

		// The supplier confirms the offer; meanwhile a cheaper one arrives.
		asOfficer(put(lanka).content("""
				{"version": 1, "supplier": "Lanka Computers", "quotedOn": "%s", "amount": 82000, "validUntil": "%s"}
				""".formatted(TODAY.minusDays(3), TODAY.plusDays(14)))).andExpect(status().isOk());
		quoted(this.officer.session(), url, "Metro Office Systems", "79500", null);
		approve(admin(), url, null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.recommendation-unexplained"));
		asAdmin(get(url)).andExpect(jsonPath("$.status").value("DEPARTMENT_APPROVED"))
			.andExpect(jsonPath("$.approval").doesNotExist());

		recommend(this.officer.session(), lanka, "Metro cannot deliver before March.").andExpect(status().isOk());
		approve(admin(), url, "Go ahead").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("APPROVED"))
			.andExpect(jsonPath("$.approval.note").value("Go ahead"))
			.andExpect(jsonPath("$.approval.supplier").value("Lanka Computers"))
			.andExpect(jsonPath("$.approval.amount").value(82000.00));
	}

	@Test
	void onceApprovedTheQuotationsStayAsTheyStood() throws Exception {
		String url = approved("Replacement printer");
		String lanka = url + "/quotations/" + JsonPath
			.<String>read(asOfficer(get(url)).andReturn().getResponse().getContentAsString(), "$.approval.quotationId");

		asOfficer(post(url + "/quotations").content("""
				{"supplier": "Late Ltd", "quotedOn": "%s", "amount": 100}
				""".formatted(TODAY))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.quotations-fixed"));
		asOfficer(put(lanka).content("""
				{"version": 1, "supplier": "Lanka Computers", "quotedOn": "%s", "amount": 1}
				""".formatted(TODAY.minusDays(3)))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.quotations-fixed"));
		asOfficer(post(lanka + "/withdraw").content("{\"reason\": \"Changed our mind\"}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.quotations-fixed"));
		recommend(this.officer.session(), lanka, "Again").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.quotations-fixed"));
		this.mockMvc
			.perform(multipart(lanka + "/files")
				.file(new MockMultipartFile("file", "quote.pdf", "application/pdf", TestScans.PDF))
				.session(this.officer.session())
				.with(csrf()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.quotations-fixed"));
		// Nor does what it asks for change, and there is no way back to a draft.
		asOfficer(put(url).content("""
				{"version": 3, "kind": "EQUIPMENT", "title": "Something else", "justification": "x", "items": []}
				""")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("procurement.not-draft"));
		move(this.officer.session(), url, "DRAFT", "Start over").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.invalid-status-transition"));
		// Everything is still there to read.
		asManager(get(url + "/quotations")).andExpect(status().isOk())
			.andExpect(jsonPath("$[0].supplier").value("Lanka Computers"));
	}

	// --- rejecting and sending back ---------------------------------------------------------

	@Test
	void aRejectedRequestEndsThereWithTheReason() throws Exception {
		String url = handedIn("Replacement printer");

		reject(this.manager.session(), url, null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		reject(admin(), url, "Not this year").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.department-decides-first"));

		reject(this.manager.session(), url, "  The old printer can be repaired.  ").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("REJECTED"))
			.andExpect(jsonPath("$.rejection.by.displayName").value("Chandra Bandara"))
			.andExpect(jsonPath("$.rejection.at", notNullValue()))
			.andExpect(jsonPath("$.rejection.note").value("The old printer can be repaired."))
			.andExpect(jsonPath("$.departmentApproval").doesNotExist())
			.andExpect(jsonPath("$.nextStatuses").isEmpty())
			.andExpect(jsonPath("$.canDecide").value(false));

		approve(this.manager.session(), url, null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.invalid-status-transition"));
		move(this.officer.session(), url, "DRAFT", "Try again").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.invalid-status-transition"));
		asOfficer(post(url + "/quotations").content("""
				{"supplier": "Late Ltd", "quotedOn": "%s", "amount": 100}
				""".formatted(TODAY))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.rejected"));

		// The final step can refuse as well, after the department agreed.
		String second = handedIn("A second printer");
		approve(this.manager.session(), second, null).andExpect(status().isOk());
		reject(this.manager.session(), second, "On second thoughts").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.decision-not-allowed"));
		reject(admin(), second, "No money left this year").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("REJECTED"))
			.andExpect(jsonPath("$.departmentApproval.by.displayName").value("Chandra Bandara"))
			.andExpect(jsonPath("$.rejection.note").value("No money left this year"));
	}

	@Test
	void aRequestThatIsSentBackIsDecidedAfresh() throws Exception {
		String url = handedIn("Replacement printer");

		// Whoever is to decide may send it back instead; a reader who is not, may not.
		JoinedMember deputy = join(this.a, "Dilani Herath", "DEPARTMENT_MANAGER", this.administration);
		approve(deputy.session(), url, null).andExpect(status().isOk());
		move(deputy.session(), url, "DRAFT", "Not mine to send back any more").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.change-not-allowed"));
		move(admin(), url, "DRAFT", null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.note-required"));
		move(admin(), url, "DRAFT", "Add the cost of installation.").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DRAFT"))
			.andExpect(jsonPath("$.submittedAt").doesNotExist())
			.andExpect(jsonPath("$.departmentApproval").doesNotExist());

		move(this.officer.session(), url, "SUBMITTED", null).andExpect(status().isOk());
		// The department's earlier approval does not carry over.
		approve(admin(), url, null).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.department-decides-first"));
		// This time the manager sends it back herself, without having written it.
		move(this.manager.session(), url, "DRAFT", "The quantity should be two.").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DRAFT"));
		move(this.manager.session(), url, "SUBMITTED", null).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.change-not-allowed"));
	}

	// --- who may, and what others are told --------------------------------------------------

	@Test
	void decidingIsForThoseWhoMayAndOnlyWithinTheirOwnInstitution() throws Exception {
		String url = handedIn("Replacement printer");
		JoinedMember staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember storeKeeper = TestInstitutions.join(this.mockMvc, this.a, "ASSET_MANAGER");
		JoinedMember financeManager = join(this.a, "Ruwan Dias", "DEPARTMENT_MANAGER", this.finance);

		for (JoinedMember member : new JoinedMember[] { staff, storeKeeper, this.officer }) {
			approve(member.session(), url, null).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("auth.forbidden"));
			reject(member.session(), url, "No").andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("auth.forbidden"));
		}
		// A manager of another department does not even see it.
		approve(financeManager.session(), url, null).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("procurement.not-found"));

		// Another institution: not under its own address, and not under this one's.
		String elsewhere = url.replace(this.a.id().toString(), this.b.id().toString());
		approve(this.b.administrator().session(), elsewhere, null).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("procurement.not-found"));
		approve(this.b.administrator().session(), url, null).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		reject(this.b.administrator().session(), elsewhere, "No").andExpect(status().isNotFound());

		approve(TestSessions.signInAsAdmin(this.mockMvc), url, null).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("institution.platform-administrator-not-allowed"));
		this.mockMvc
			.perform(post(url + "/approve").with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
			.andExpect(status().isUnauthorized());

		asOfficer(get(url)).andExpect(jsonPath("$.status").value("SUBMITTED"));
	}

	@Test
	void theCaseARequestCameFromIsToldWhenItIsApprovedOrRejected() throws Exception {
		String caseId = reportedCase("Printer keeps jamming");
		String timeline = base(this.a) + "/cases/" + caseId + "/timeline";
		String url = handedIn("Replacement printer", "\"caseId\": \"" + caseId + "\"");

		// The department's step is not news for the case; the final one is.
		approve(this.manager.session(), url, null).andExpect(status().isOk());
		asOfficer(get(timeline)).andExpect(jsonPath("$.content[*].type", not(hasItem("PROCUREMENT_APPROVED"))));
		approve(admin(), url, null).andExpect(status().isOk());
		asOfficer(get(timeline)).andExpect(jsonPath("$.content[-1].type").value("PROCUREMENT_APPROVED"))
			.andExpect(jsonPath("$.content[-1].note").value(Matchers
				.matchesPattern("PR-\\d{4}-\\d{4}: Replacement printer\\. Approved, to be bought from Lanka Computers"
						+ " for Rs 82,000\\.00")))
			.andExpect(jsonPath("$.content[-1].actor.membershipId")
				.value(adminMembership().toString()));

		String refused = handedIn("A second printer", "\"caseId\": \"" + caseId + "\"");
		reject(this.manager.session(), refused, "One is enough").andExpect(status().isOk());
		asOfficer(get(timeline)).andExpect(jsonPath("$.content[-1].type").value("PROCUREMENT_REJECTED"))
			.andExpect(jsonPath("$.content[-1].note", containsString("A second printer. Rejected: One is enough")));
		// The case itself is left where it was.
		asOfficer(get(base(this.a) + "/cases/" + caseId)).andExpect(jsonPath("$.status").value("REPORTED"));
	}

	// --- the database -----------------------------------------------------------------------

	private UUID quotationOf(UUID request) {
		return TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> this.jdbcTemplate
			.queryForObject("SELECT id FROM procurement_quotation WHERE request_id = ?", UUID.class, request));
	}

	@Test
	void theDatabaseHoldsTheRulesOfApprovalItself() throws Exception {
		UUID waiting = UUID.fromString(idOf(handedIn("Replacement printer")));
		String otherUrl = handedIn("A second printer");
		UUID quotationOfOther = quotationOf(UUID.fromString(idOf(otherUrl)));
		UUID ownQuotation = quotationOf(waiting);
		UUID asker = this.officer.membershipId();
		UUID decider = this.manager.membershipId();

		refusedIn(this.a, "UPDATE procurement_request SET status = 'FORGOTTEN' WHERE id = ?",
				"ck_procurement_request_status", waiting);
		// A stage says what it took to get there.
		refusedIn(this.a, "UPDATE procurement_request SET status = 'DEPARTMENT_APPROVED' WHERE id = ?",
				"ck_procurement_request_department_approval", waiting);
		refusedIn(this.a, "UPDATE procurement_request SET department_approved_at = now() WHERE id = ?",
				"ck_procurement_request_department_approval", waiting);
		refusedIn(this.a, """
				UPDATE procurement_request SET status = 'APPROVED', department_approved_by = ?,
				       department_approved_at = now() WHERE id = ?""", "ck_procurement_request_final_approval",
				decider, waiting);
		// The final approval does not come before the department's, and names what it was given on.
		refusedIn(this.a, """
				UPDATE procurement_request SET approved_by = ?, approved_at = now(), approved_quotation_id = ?,
				       approved_amount = 82000 WHERE id = ?""", "ck_procurement_request_final_approval", decider,
				ownQuotation, waiting);
		// Nobody decides a request they asked for themselves.
		refusedIn(this.a, """
				UPDATE procurement_request SET status = 'DEPARTMENT_APPROVED', department_approved_by = ?,
				       department_approved_at = now() WHERE id = ?""", "ck_procurement_request_not_own_decision",
				asker, waiting);
		refusedIn(this.a, """
				UPDATE procurement_request SET status = 'REJECTED', rejected_by = ?, rejected_at = now(),
				       rejected_reason = 'No' WHERE id = ?""", "ck_procurement_request_not_own_decision", asker,
				waiting);
		// A request is approved on one of its own quotations.
		refusedIn(this.a, """
				UPDATE procurement_request SET status = 'APPROVED', department_approved_by = ?,
				       department_approved_at = now(), approved_by = ?, approved_at = now(),
				       approved_quotation_id = ?, approved_amount = 82000 WHERE id = ?""",
				"fk_procurement_request_approved_quotation", decider, decider, quotationOfOther, waiting);
		// Exactly the rejected requests say who rejected them and why.
		refusedIn(this.a, "UPDATE procurement_request SET status = 'REJECTED' WHERE id = ?",
				"ck_procurement_request_rejection", waiting);
		refusedIn(this.a, "UPDATE procurement_request SET rejected_reason = 'No' WHERE id = ?",
				"ck_procurement_request_rejection", waiting);
		// Whoever decides is a member of the same institution.
		refusedIn(this.a, """
				UPDATE procurement_request SET status = 'DEPARTMENT_APPROVED', department_approved_by = ?,
				       department_approved_at = now() WHERE id = ?""",
				"fk_procurement_request_department_approved_by", membershipOf(this.b), waiting);
	}

}
