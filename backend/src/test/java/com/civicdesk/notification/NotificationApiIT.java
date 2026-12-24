package com.civicdesk.notification;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.JoinedMember;
import com.civicdesk.TestSessions;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A member's inbox: what is in it, how it is read, and that nobody else reaches it. */
class NotificationApiIT extends NotificationScenario {

	@Autowired
	Notifier notifier;

	private final UUID record = UUID.randomUUID();

	private Notice notice(String message) {
		return new Notice(NotificationKind.CASE_COMMENTED, NotificationSubject.CASE, this.record, "IT-2026-0042",
				message);
	}

	/** Tells the given members of the first institution, as the application does inside a request. */
	private void tell(String message, UUID actor, UUID... recipients) {
		TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> {
			this.notifier.tell(notice(message), Arrays.asList(recipients), actor);
			return null;
		});
	}

	private String notifications() {
		return in("/notifications");
	}

	@Test
	void aMemberReadsTheirInboxNewestFirstAndMarksWhatTheyHaveRead() throws Exception {
		tell("First.", this.admin, this.staff.membershipId());
		tell("Second.", this.admin, this.staff.membershipId());
		tell("Third.", this.officer.membershipId(), this.staff.membershipId());

		as(this.staff, get(notifications())).andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].message", contains("Third.", "Second.", "First.")))
			.andExpect(jsonPath("$.page.totalElements").value(3))
			.andExpect(jsonPath("$.content[0].kind").value("CASE_COMMENTED"))
			.andExpect(jsonPath("$.content[0].reminder").value(false))
			.andExpect(jsonPath("$.content[0].subject.type").value("CASE"))
			.andExpect(jsonPath("$.content[0].subject.id").value(this.record.toString()))
			.andExpect(jsonPath("$.content[0].subject.reference").value("IT-2026-0042"))
			.andExpect(jsonPath("$.content[0].subject.partId").doesNotExist())
			.andExpect(jsonPath("$.content[0].actor.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.content[0].actor.displayName", notNullValue()))
			.andExpect(jsonPath("$.content[0].occurredAt", notNullValue()))
			.andExpect(jsonPath("$.content[0].read").value(false))
			.andExpect(jsonPath("$.content[0].readAt").doesNotExist());
		as(this.staff, get(notifications() + "/unread-count")).andExpect(status().isOk())
			.andExpect(jsonPath("$.unread").value(3));
		as(this.staff, get(notifications() + "?size=2&page=1")).andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].message").value("First."));
		as(this.staff, get(notifications() + "?sort=occurredAt,asc"))
			.andExpect(jsonPath("$.content[*].message", contains("First.", "Second.", "Third.")));
		as(this.staff, get(notifications() + "?sort=message")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));

		String second = JsonPath.read(inbox(this.staff.session()), "$.content[1].id");
		String readAt = JsonPath.read(as(this.staff, post(notifications() + "/" + second + "/read"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("Second."))
			.andExpect(jsonPath("$.read").value(true))
			.andReturn()
			.getResponse()
			.getContentAsString(), "$.readAt");
		// Reading it again changes nothing: it keeps when it was first read.
		as(this.staff, post(notifications() + "/" + second + "/read")).andExpect(status().isOk())
			.andExpect(jsonPath("$.readAt").value(readAt));
		as(this.staff, get(notifications() + "/unread-count")).andExpect(jsonPath("$.unread").value(2));
		as(this.staff, get(notifications() + "?read=false"))
			.andExpect(jsonPath("$.content[*].message", contains("Third.", "First.")));
		as(this.staff, get(notifications() + "?read=true"))
			.andExpect(jsonPath("$.content[*].message", contains("Second.")));

		as(this.staff, post(notifications() + "/read-all")).andExpect(status().isOk())
			.andExpect(jsonPath("$.marked").value(2));
		as(this.staff, post(notifications() + "/read-all")).andExpect(jsonPath("$.marked").value(0));
		as(this.staff, get(notifications() + "/unread-count")).andExpect(jsonPath("$.unread").value(0));
		// Nothing is taken out of the inbox by reading it.
		as(this.staff, get(notifications())).andExpect(jsonPath("$.page.totalElements").value(3))
			.andExpect(jsonPath("$.content[*].read", contains(true, true, true)));
		// And what was read first kept its own moment.
		as(this.staff, get(notifications() + "?read=true")).andExpect(jsonPath("$.content[1].readAt").value(readAt));
	}

	@Test
	void nobodyIsToldOfTheirOwnDoingAndOnlyWorkingMembersAreTold() throws Exception {
		JoinedMember leaving = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		asAdmin(post(in("/members/" + leaving.membershipId() + "/suspend"))).andExpect(status().isOk());

		// The officer did it; the staff member is named twice; one is suspended; one is nobody.
		tell("The printer works again.", this.officer.membershipId(), this.officer.membershipId(),
				this.staff.membershipId(), this.staff.membershipId(), leaving.membershipId(), null,
				this.manager.membershipId());

		assertThat(kinds(this.officer)).isEmpty();
		assertThat(kinds(this.staff)).containsExactly("CASE_COMMENTED");
		assertThat(kinds(this.manager)).containsExactly("CASE_COMMENTED");
		assertThat(inAllOf(this.a.id())).isEqualTo(2);

		// A member of another institution cannot be told from here, whatever the caller says.
		UUID outsider = membershipOf(this.b);
		tell("Not for you.", this.officer.membershipId(), outsider);
		assertThat(inAllOf(this.a.id())).isEqualTo(2);
		assertThat(inAllOf(this.b.id())).isZero();

		// A reminder is not something somebody did, so it does not go this way.
		assertThatIllegalArgumentException()
			.isThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> {
				this.notifier.tell(new Notice(NotificationKind.CASE_STALE, NotificationSubject.CASE, this.record,
						"IT-2026-0042", "Nothing has happened."), List.of(this.staff.membershipId()), this.admin);
				return null;
			}));
	}

	@Test
	void aMemberReachesNoInboxButTheirOwn() throws Exception {
		tell("For the staff member.", this.admin, this.staff.membershipId());
		tell("For the officer.", this.admin, this.officer.membershipId());
		String staffs = JsonPath.read(inbox(this.staff.session()), "$.content[0].id");

		// Everyone has an inbox, ordinary staff too, and it holds their own notifications only.
		as(this.staff, get(notifications()))
			.andExpect(jsonPath("$.content[*].message", contains("For the staff member.")));
		as(this.officer, get(notifications())).andExpect(jsonPath("$.content[*].message", contains("For the officer.")));
		asAdmin(get(notifications())).andExpect(jsonPath("$.content", hasSize(0)));
		asAdmin(get(notifications() + "/unread-count")).andExpect(jsonPath("$.unread").value(0));

		// Somebody else's notification is reported like one that does not exist, also to the
		// administrator, and marking everything as read touches only one's own.
		as(this.officer, post(notifications() + "/" + staffs + "/read")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("notification.not-found"));
		asAdmin(post(notifications() + "/" + staffs + "/read")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("notification.not-found"));
		as(this.officer, post(notifications() + "/" + UUID.randomUUID() + "/read")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("notification.not-found"));
		as(this.officer, post(notifications() + "/read-all")).andExpect(jsonPath("$.marked").value(1));
		as(this.staff, get(notifications() + "/unread-count")).andExpect(jsonPath("$.unread").value(1));

		// Another institution.
		MockHttpSession other = this.b.administrator().session();
		as(other, get(notifications())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(other, post(notifications() + "/read-all")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(other, get(base(this.b) + "/notifications")).andExpect(jsonPath("$.content", hasSize(0)));
		as(other, post(base(this.b) + "/notifications/" + staffs + "/read")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("notification.not-found"));
		as(this.staff, get(notifications() + "/unread-count")).andExpect(jsonPath("$.unread").value(1));

		// Neither the platform administrator nor somebody who is not signed in has an inbox here.
		as(TestSessions.signInAsAdmin(this.mockMvc), get(notifications())).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("institution.platform-administrator-not-allowed"));
		this.mockMvc.perform(get(notifications())).andExpect(status().isUnauthorized());
		this.mockMvc.perform(get(notifications() + "/unread-count")).andExpect(status().isUnauthorized());
	}

	@Test
	void theDatabaseLetsOnlyTheReadMarkChange() throws Exception {
		tell("As it was written.", this.admin, this.staff.membershipId());
		String id = JsonPath.read(inbox(this.staff.session()), "$.content[0].id");

		assertThatThrownBy(() -> update("UPDATE notification SET message = 'Rewritten.' WHERE id = ?::uuid", id))
			.isInstanceOf(DataAccessException.class)
			.hasStackTraceContaining("permission denied");
		assertThatThrownBy(() -> update("UPDATE notification SET recipient = ?::uuid WHERE id = ?::uuid",
				this.officer.membershipId().toString(), id))
			.isInstanceOf(DataAccessException.class)
			.hasStackTraceContaining("permission denied");
		assertThatThrownBy(() -> update("DELETE FROM notification WHERE id = ?::uuid", id))
			.isInstanceOf(DataAccessException.class)
			.hasStackTraceContaining("permission denied");
		assertThat(update("UPDATE notification SET read_at = now() WHERE id = ?::uuid", id)).isEqualTo(1);

		// Nobody is told of their own doing, whatever the application does.
		assertThatThrownBy(() -> update("""
				INSERT INTO notification (institution_id, recipient, kind, subject_type, subject_id,
				                          subject_reference, message, actor)
				VALUES (?::uuid, ?::uuid, 'CASE_COMMENTED', 'CASE', ?::uuid, 'IT-2026-0042', 'To myself.', ?::uuid)
				""", this.a.id().toString(), this.admin.toString(), this.record.toString(), this.admin.toString()))
			.isInstanceOf(DataAccessException.class)
			.hasStackTraceContaining("ck_notification_not_own");
		// And a notification is for a member of its own institution.
		assertThatThrownBy(() -> update("""
				INSERT INTO notification (institution_id, recipient, kind, subject_type, subject_id,
				                          subject_reference, message)
				VALUES (?::uuid, ?::uuid, 'CASE_STALE', 'CASE', ?::uuid, 'IT-2026-0042', 'For an outsider.')
				""", this.a.id().toString(), membershipOf(this.b).toString(), this.record.toString()))
			.isInstanceOf(DataAccessException.class)
			.hasStackTraceContaining("fk_notification_recipient");

		as(this.staff, get(notifications())).andExpect(jsonPath("$.content[0].message").value("As it was written."))
			.andExpect(jsonPath("$.content[0].read").value(true));
	}

	private int update(String sql, Object... arguments) {
		return TestData.inInstitution(this.transactionTemplate, this.a.id(),
				() -> this.jdbcTemplate.update(sql, arguments));
	}

	/** How many notifications an institution holds, in all inboxes together. */
	private long inAllOf(UUID institutionId) {
		return TestData.inInstitution(this.transactionTemplate, institutionId,
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM notification", Long.class));
	}

}
