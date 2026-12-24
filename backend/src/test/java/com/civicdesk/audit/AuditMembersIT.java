package com.civicdesk.audit;

import com.civicdesk.TestInstitutions;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What is done to an institution's people, departments and locations is written to its audit log. */
class AuditMembersIT extends AuditScenario {

	private String ofStaff() {
		return "area=MEMBER&subjectId=" + this.staff.membershipId();
	}

	private void change(String roles, String departmentId, String locationId) throws Exception {
		asAdmin(put(in("/members/" + this.staff.membershipId())).content("""
				{"roles": [%s], "departmentId": %s, "locationId": %s}
				""".formatted(roles, quoted(departmentId), quoted(locationId)))).andExpect(status().isOk());
	}

	@Test
	void anInvitationAndItsAcceptanceAreWrittenDown() throws Exception {
		assertThat(logged(ofStaff(), "action")).containsExactly("INVITED", "JOINED");
		log(ofStaff())
			.andExpect(jsonPath("$.content[0].summary")
				.value("Invited: Sunil Fernando as Staff, placed in Administration, no location"))
			.andExpect(jsonPath("$.content[0].actor.membershipId").value(this.admin.toString()))
			.andExpect(jsonPath("$.content[0].area").value("MEMBER"))
			.andExpect(jsonPath("$.content[0].areaLabel").value("Members"))
			.andExpect(jsonPath("$.content[0].subject.id").value(this.staff.membershipId().toString()))
			.andExpect(jsonPath("$.content[0].subject.reference").value(this.staff.email()))
			// Accepting is the person's own doing.
			.andExpect(jsonPath("$.content[1].summary").value("Joined: Sunil Fernando accepted the invitation"))
			.andExpect(jsonPath("$.content[1].actor.membershipId").value(this.staff.membershipId().toString()))
			.andExpect(jsonPath("$.content[1].actor.displayName").value("Sunil Fernando"));
	}

	@Test
	void theFirstAdministratorWasInvitedByThePlatformWhichIsNoMember() throws Exception {
		assertThat(logged("subjectId=" + this.admin, "action")).containsExactly("INVITED", "JOINED");
		log("subjectId=" + this.admin).andExpect(jsonPath("$.content[0].actor").value(nullValue()))
			.andExpect(jsonPath("$.content[0].summary", startsWith("Invited: ")))
			.andExpect(jsonPath("$.content[0].subject.reference").value(this.a.administrator().email()))
			.andExpect(jsonPath("$.content[1].actor.membershipId").value(this.admin.toString()));
	}

	@Test
	void aChangeOfRolesAndAChangeOfPlacementAreEachWrittenDownWithBeforeAndAfter() throws Exception {
		change("\"STAFF\", \"IT_OFFICER\"", null, this.headOffice);

		assertThat(logged(ofStaff(), "summary")).endsWith(
				"Roles changed: Sunil Fernando from Staff to IT Officer, Staff",
				"Placement changed: Sunil Fernando from Administration, no location to no department, Head Office");
		log(ofStaff() + "&action=ROLES_CHANGED")
			.andExpect(jsonPath("$.content[0].actor.membershipId").value(this.admin.toString()));
	}

	@Test
	void onlyWhatChangedIsWrittenDown() throws Exception {
		change("\"STAFF\"", this.administration, this.headOffice);
		assertThat(logged(ofStaff(), "action")).containsExactly("INVITED", "JOINED", "PLACEMENT_CHANGED");

		change("\"IT_OFFICER\"", this.administration, this.headOffice);
		assertThat(logged(ofStaff(), "action")).containsExactly("INVITED", "JOINED", "PLACEMENT_CHANGED",
				"ROLES_CHANGED");

		// Saving the same again changes nothing, so there is nothing to tell.
		change("\"IT_OFFICER\"", this.administration, this.headOffice);
		assertThat(logged(ofStaff(), "action")).hasSize(4);
	}

	@Test
	void suspendingReinstatingAndRemovingAreWrittenDown() throws Exception {
		String member = in("/members/" + this.staff.membershipId());
		asAdmin(post(member + "/suspend")).andExpect(status().isOk());
		asAdmin(post(member + "/reinstate")).andExpect(status().isOk());
		asAdmin(post(member + "/remove")).andExpect(status().isOk());

		assertThat(logged(ofStaff(), "summary")).endsWith("Suspended: Sunil Fernando", "Reinstated: Sunil Fernando",
				"Removed: Sunil Fernando");
		assertThat(logged(ofStaff() + "&actor=" + this.admin, "action")).containsExactly("INVITED", "SUSPENDED",
				"REINSTATED", "REMOVED");
	}

	@Test
	void anInvitationThatIsCancelledAndGivenAgainTellsItsWholeStory() throws Exception {
		String email = TestInstitutions.uniqueEmail();
		String invited = TestInstitutions.inviteMemberRequest(this.mockMvc, this.a, email, null, null, "STAFF")
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		String membershipId = JsonPath.read(invited, "$.membershipId");
		asAdmin(post(in("/members/" + membershipId + "/remove"))).andExpect(status().isOk());
		TestInstitutions.inviteMemberRequest(this.mockMvc, this.a, email, null, null, "STAFF").andExpect(status().isCreated());

		assertThat(logged("subjectId=" + membershipId, "action")).containsExactly("INVITED", "REMOVED", "INVITED");
		log("subjectId=" + membershipId)
			.andExpect(jsonPath("$.content[1].summary",
					endsWith(", whose invitation was still open")))
			.andExpect(jsonPath("$.content[2].summary", endsWith("as Staff (invited again)")));
	}

	@Test
	void departmentsAndLocationsAreWrittenDownFromTheirCreationOn() throws Exception {
		asAdmin(put(in("/departments/" + this.administration))
			.content("{\"code\": \"GA\", \"name\": \"General Administration\", \"version\": 0}"))
			.andExpect(status().isOk());
		asAdmin(post(in("/departments/" + this.administration + "/deactivate"))).andExpect(status().isOk());
		asAdmin(post(in("/departments/" + this.administration + "/reactivate"))).andExpect(status().isOk());
		asAdmin(put(in("/locations/" + this.headOffice))
			.content("{\"code\": \"HO\", \"name\": \"Head Office\", \"type\": \"HEAD_OFFICE\", \"version\": 0}"))
			.andExpect(status().isOk());

		assertThat(logged("area=STRUCTURE&subjectId=" + this.administration, "summary")).containsExactly(
				"Department created: Administration (ADM)",
				"Department changed: General Administration (GA), until now Administration (ADM)",
				"Department deactivated: General Administration (GA)",
				"Department reactivated: General Administration (GA)");
		// The name and code stayed, so there is no "until now" to give.
		assertThat(logged("area=STRUCTURE&subjectId=" + this.headOffice, "summary"))
			.containsExactly("Location created: Head Office (HO)", "Location changed: Head Office (HO)");
		log("area=STRUCTURE&action=DEPARTMENT_CHANGED")
			.andExpect(jsonPath("$.content[0].subject.reference").value("GA"))
			.andExpect(jsonPath("$.content[0].actor.membershipId").value(this.admin.toString()))
			.andExpect(jsonPath("$.content[0].areaLabel").value("Departments and locations"));
	}

	@Test
	void whatWasRefusedLeavesNoLine() throws Exception {
		long before = linesInLog();

		asAdmin(post(in("/departments")).content("{\"code\": \"ADM\", \"name\": \"Another Administration\"}"))
			.andExpect(status().isConflict());
		asAdmin(post(in("/members/" + this.admin + "/suspend"))).andExpect(status().isConflict());
		as(this.officer, post(in("/members/" + this.staff.membershipId() + "/suspend")))
			.andExpect(status().isForbidden());

		assertThat(linesInLog()).isEqualTo(before);
	}

}
