package com.civicdesk.notification;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.JoinedMember;
import com.civicdesk.TestSessions;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The daily look at what is waiting. Each test takes the look itself, as it would be taken
 * some days from now, so nothing has to be written into the past.
 */
class ReminderIT extends NotificationScenario {

	@Autowired
	ReminderRun reminders;

	private final Instant now = Instant.now();

	/**
	 * Takes the daily look as it would be taken so many days from now, in the two institutions
	 * of this test: every test shares one database, and the others leave hundreds behind.
	 */
	private void lookAfter(int days) {
		this.reminders.runAsOf(this.now.plus(Duration.ofDays(days)),
				(institution) -> institution.id().equals(this.a.id()) || institution.id().equals(this.b.id()));
	}

	@Test
	void anOpenCaseThatGoesQuietIsBroughtUpAgainButNotEveryDay() throws Exception {
		JoinedMember second = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		String url = reported(this.staff.session(), "SERVICE_REQUEST", "Cannot print");

		lookAfter(6);
		assertThat(kinds(this.officer, "CASE_STALE")).isEmpty();

		// Nobody works on it, so it goes to the IT Officers.
		lookAfter(8);
		assertThat(kinds(this.officer, "CASE_STALE")).hasSize(1);
		assertThat(kinds(second, "CASE_STALE")).hasSize(1);
		assertThat(messages(this.officer.session(), "CASE_STALE")).containsExactly(
				"Nothing has happened on \"Cannot print\" for 7 days. It is reported and nobody works on it.");
		assertThat(this.<Boolean>latest(this.officer.session(), "reminder")).isTrue();
		assertThat(this.<Object>latest(this.officer.session(), "actor")).isNull();
		assertThat(this.<String>latest(this.officer.session(), "subject.type")).isEqualTo("CASE");
		assertThat(kinds(adminSession())).isEmpty();
		assertThat(kinds(this.staff)).isEmpty();

		// Not again the next morning, but again a week on.
		lookAfter(9);
		assertThat(kinds(this.officer, "CASE_STALE")).hasSize(1);
		lookAfter(16);
		assertThat(kinds(this.officer, "CASE_STALE")).hasSize(2);
		assertThat(kinds(second, "CASE_STALE")).hasSize(2);

		// Once somebody works on it, they alone are reminded.
		move(second.session(), url, "IN_PROGRESS", null).andExpect(status().isOk());
		lookAfter(30);
		assertThat(kinds(second, "CASE_STALE")).hasSize(3);
		assertThat(messages(second.session(), "CASE_STALE")).last()
			.isEqualTo("Nothing has happened on \"Cannot print\" for 7 days. It is in progress.");
		assertThat(kinds(this.officer, "CASE_STALE")).hasSize(2);

		// A finished case is left alone.
		move(second.session(), url, "RESOLVED", "\"resolution\": \"Reinstalled the driver.\"").andExpect(status().isOk());
		move(second.session(), url, "CLOSED", null).andExpect(status().isOk());
		lookAfter(60);
		assertThat(kinds(second, "CASE_STALE")).hasSize(3);
	}

	@Test
	void aRequestWaitingForADecisionAndAnOrderThatIsLateAreBroughtUp() throws Exception {
		JoinedMember keeper = TestInstitutions.join(this.mockMvc, this.a, "ASSET_MANAGER");
		String url = drafted(this.officer.session(), "Printer for Administration", this.administration);
		move(this.officer.session(), url, "SUBMITTED", null).andExpect(status().isOk());

		lookAfter(2);
		assertThat(kinds(this.manager)).containsExactly("PROCUREMENT_SUBMITTED");

		// Three days on, whoever is to decide is reminded: the department's manager.
		lookAfter(4);
		assertThat(kinds(this.manager)).containsExactly("PROCUREMENT_SUBMITTED", "PROCUREMENT_DECISION_WAITING");
		assertThat(messages(this.manager.session(), "PROCUREMENT_DECISION_WAITING"))
			.containsExactly("\"Printer for Administration\" has waited 3 days or more for your decision.");
		assertThat(kinds(adminSession())).isEmpty();

		// After the department's approval it waits for the administrator instead.
		as(this.manager, post(url + "/approve").content("{}")).andExpect(status().isOk());
		lookAfter(4);
		assertThat(kinds(adminSession())).containsExactly("PROCUREMENT_DEPARTMENT_APPROVED",
				"PROCUREMENT_DECISION_WAITING");
		assertThat(kinds(this.manager)).hasSize(2);

		asAdmin(post(url + "/approve").content("{}")).andExpect(status().isOk());
		as(this.officer, post(url + "/order")
			.content("{\"orderReference\": \"PO/7\", \"orderedOn\": \"%s\", \"expectedOn\": \"%s\"}".formatted(TODAY,
					TODAY.plusDays(2))))
			.andExpect(status().isOk());

		// On the expected day it is not late yet.
		lookAfter(2);
		assertThat(kinds(this.officer, "PROCUREMENT_ORDER")).isEmpty();
		// The day after, those who place the orders hear: IT Officers and Asset Managers.
		lookAfter(3);
		assertThat(kinds(this.officer, "PROCUREMENT_ORDER")).containsExactly("PROCUREMENT_ORDER_OVERDUE");
		assertThat(kinds(keeper)).containsExactly("PROCUREMENT_ORDER_OVERDUE");
		assertThat(messages(keeper.session(), "PROCUREMENT_ORDER_OVERDUE"))
			.containsExactly("Order PO/7 for \"Printer for Administration\" was expected by " + TODAY.plusDays(2)
					+ " and has not arrived.");
		assertThat(kinds(adminSession(), "PROCUREMENT_ORDER")).isEmpty();
		assertThat(kinds(this.manager)).hasSize(2);

		// Once it has arrived there is nothing to remind of, and nothing waits for a decision.
		as(keeper, post(url + "/receipt").content("{\"receivedOn\": \"%s\"}".formatted(TODAY))).andExpect(status().isOk());
		lookAfter(12);
		assertThat(kinds(this.officer, "PROCUREMENT_ORDER")).hasSize(1);
		assertThat(kinds(keeper, "PROCUREMENT_ORDER")).hasSize(1);
		assertThat(kinds(adminSession(), "PROCUREMENT_DECISION")).hasSize(1);
	}

	@Test
	void somethingToDoAboutAProblemIsBroughtUpTheDayBeforeItIsDueAndWhenItIsLate() throws Exception {
		String problem = in("/problems/") + id(as(this.officer, post(in("/problems")).content("""
				{"title": "Core switch keeps failing", "description": "Third time this quarter.",
				 "category": "NETWORK"}
				""")));
		String shelf = action(problem, "Clear the shelf under the switch.");
		String cable = action(problem, "Label the uplink cables.");
		assertThat(kinds(this.staff)).containsExactly("ACTION_ASSIGNED", "ACTION_ASSIGNED");

		lookAfter(1);
		assertThat(kinds(this.staff, "ACTION_DUE")).isEmpty();

		// Both are due in three days: two days on, that is tomorrow. Each is its own reminder,
		// though both are about the same problem.
		lookAfter(2);
		assertThat(kinds(this.staff, "ACTION_DUE")).containsExactly("ACTION_DUE_SOON", "ACTION_DUE_SOON");
		assertThat(messages(this.staff.session(), "ACTION_DUE_SOON")).containsExactlyInAnyOrder(
				"This is due tomorrow: Clear the shelf under the switch.",
				"This is due tomorrow: Label the uplink cables.");

		// On the day itself there is nothing new to say; the day after, they are late.
		lookAfter(3);
		assertThat(kinds(this.staff, "ACTION_OVERDUE")).isEmpty();
		lookAfter(4);
		assertThat(kinds(this.staff, "ACTION_OVERDUE")).hasSize(2);
		assertThat(messages(this.staff.session(), "ACTION_OVERDUE")).contains("This was due on " + TODAY.plusDays(3)
				+ " and is not done: Clear the shelf under the switch.");

		// One gets done. A week on, only the other is brought up again.
		as(this.officer, post(problem + "/actions/" + shelf + "/complete").content("{\"note\": \"Cleared.\"}"))
			.andExpect(status().isOk());
		lookAfter(12);
		assertThat(kinds(this.staff, "ACTION_OVERDUE")).hasSize(3);
		assertThat(this.<String>latest(this.staff.session(), "subject.partId")).isEqualTo(cable);
		assertThat(this.<String>latest(this.staff.session(), "subject.type")).isEqualTo("PROBLEM");
	}

	/** Something the staff member is asked to do about a problem within three days; its id. */
	private String action(String problem, String description) throws Exception {
		return id(as(this.officer, post(problem + "/actions").content("""
				{"description": "%s", "assignedTo": "%s", "dueOn": "%s"}
				""".formatted(description, this.staff.membershipId(), TODAY.plusDays(3)))));
	}

	@Test
	void anItemThatLeftAndWasNeverReceivedIsBroughtUpToWhoeverAskedForTheTransfer() throws Exception {
		String transfer = in("/transfers/") + id(as(this.officer, post(in("/transfers")).content("""
				{"itemDescription": "HP LaserJet Pro", "reason": "To the vendor for repair",
				 "from": {"locationId": "%s"}, "to": {"place": "Vendor workshop, Colombo"}}
				""".formatted(this.headOffice))));
		// Asked for but still here: nothing is on its way.
		lookAfter(20);
		assertThat(kinds(this.officer, "TRANSFER_NOT")).isEmpty();

		asAdmin(put(transfer + "/dispatch")
			.content("{\"dispatchedOn\": \"%s\", \"handedOverBy\": \"K. Perera\"}".formatted(TODAY)))
			.andExpect(status().isOk());
		lookAfter(6);
		assertThat(kinds(this.officer, "TRANSFER_NOT")).isEmpty();

		lookAfter(8);
		assertThat(kinds(this.officer, "TRANSFER_NOT")).containsExactly("TRANSFER_NOT_RECEIVED");
		assertThat(messages(this.officer.session(), "TRANSFER_NOT_RECEIVED")).singleElement()
			.asString()
			.contains("HP LaserJet Pro. Left on " + TODAY + " and nobody has said that it arrived.");
		// Whoever dispatched it is not whoever asked for it.
		assertThat(kinds(adminSession(), "TRANSFER_NOT")).isEmpty();

		asAdmin(put(transfer + "/receipt")
			.content("{\"receivedOn\": \"%s\", \"receivedBy\": \"Vendor front desk\"}".formatted(TODAY)))
			.andExpect(status().isOk());
		lookAfter(16);
		assertThat(kinds(this.officer, "TRANSFER_NOT")).hasSize(1);
	}

	@Test
	void aWarrantyAboutToEndIsBroughtUpToTheAssetManagers() throws Exception {
		JoinedMember keeper = TestInstitutions.join(this.mockMvc, this.a, "ASSET_MANAGER");
		asset(keeper, "HP LaserJet Pro", 20);
		asset(keeper, "Dell OptiPlex 7010", 60);
		String mistake = asset(keeper, "Entered twice", 10);
		as(keeper, post(in("/assets/" + mistake + "/withdraw")).content("{\"reason\": \"Entered twice.\"}"))
			.andExpect(status().isOk());

		lookAfter(0);

		assertThat(kinds(keeper)).containsExactly("WARRANTY_ENDING");
		assertThat(messages(keeper.session(), "WARRANTY_ENDING"))
			.containsExactly("The warranty of HP LaserJet Pro ends on " + TODAY.plusDays(20) + ".");
		as(keeper, get(in("/notifications"))).andExpect(jsonPath("$.content[0].subject.type").value("ASSET"))
			.andExpect(jsonPath("$.content[0].subject.reference", startsWith("AST-")))
			.andExpect(jsonPath("$.content[0].reminder").value(true));
		// IT Officers and the administrator may keep the register too, but it is not their daily work.
		assertThat(kinds(this.officer)).isEmpty();
		assertThat(kinds(adminSession())).isEmpty();

		lookAfter(3);
		assertThat(kinds(keeper)).hasSize(1);
		lookAfter(8);
		assertThat(kinds(keeper)).hasSize(2);
		// Five weeks on, the first warranty is over and the second is within a month of ending.
		lookAfter(35);
		assertThat(kinds(keeper)).hasSize(3);
		assertThat(messages(keeper.session(), "WARRANTY_ENDING")).last()
			.isEqualTo("The warranty of Dell OptiPlex 7010 ends on " + TODAY.plusDays(60) + ".");
	}

	/** An asset whose warranty ends so many days from today; its id. */
	private String asset(JoinedMember keeper, String description, int warrantyDays) throws Exception {
		return id(as(keeper, post(in("/assets")).content("""
				{"category": "PRINTER", "description": "%s", "locationId": "%s", "warrantyUntil": "%s"}
				""".formatted(description, this.headOffice, TODAY.plusDays(warrantyDays)))));
	}

	@Test
	void eachInstitutionIsRemindedOfItsOwnRecordsAndOneThatIsNotInUseOfNothing() throws Exception {
		JoinedMember theirs = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		String ours = reported(this.staff.session(), "SERVICE_REQUEST", "Cannot print");
		String theirCase = id(as(this.b.administrator().session(), post(base(this.b) + "/cases").content("""
				{"type": "SERVICE_REQUEST", "category": "PRINTER", "title": "Their own trouble", "description": "Help."}
				""")));

		lookAfter(8);

		List<String> oursTold = JsonPath.read(inbox(this.officer.session()),
				"$.content[?(@.kind == 'CASE_STALE')].subject.id");
		List<String> theirsTold = JsonPath.read(inbox(this.b, theirs.session()),
				"$.content[?(@.kind == 'CASE_STALE')].subject.id");
		assertThat(oursTold).containsExactly(ours.substring(ours.lastIndexOf('/') + 1));
		assertThat(theirsTold).containsExactly(theirCase);

		// An institution that is not in use is not looked at.
		as(TestSessions.signInAsAdmin(this.mockMvc), post("/api/v1/platform/institutions/" + this.b.id() + "/suspend")
			.content("{\"reason\": \"Not in use for now.\"}")).andExpect(status().isOk());
		lookAfter(16);

		assertThat(kinds(this.officer, "CASE_STALE")).hasSize(2);
		assertThat(TestData.inInstitution(this.transactionTemplate, this.b.id(), () -> this.jdbcTemplate
			.queryForObject("SELECT count(*) FROM notification WHERE kind = 'CASE_STALE'", Long.class))).isEqualTo(1);
	}

}
