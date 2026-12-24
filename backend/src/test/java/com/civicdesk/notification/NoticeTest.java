package com.civicdesk.notification;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class NoticeTest {

	private static final UUID RECORD = UUID.randomUUID();

	@Test
	void aNoticeSaysWhatItIsAboutInTidyWords() {
		Notice notice = new Notice(NotificationKind.CASE_REPORTED, NotificationSubject.CASE, RECORD, " IT-2026-0042 ",
				"  A new case was reported.  ");

		assertThat(notice.reference()).isEqualTo("IT-2026-0042");
		assertThat(notice.message()).isEqualTo("A new case was reported.");
		// It is about the record as a whole unless a part is named.
		assertThat(notice.partId()).isNull();
	}

	@Test
	void whatDoesNotFitIsCutOffAndMarked() {
		Notice notice = new Notice(NotificationKind.CASE_COMMENTED, NotificationSubject.CASE, RECORD, "IT-2026-0042",
				"x".repeat(600));

		assertThat(notice.message()).hasSize(500).endsWith("x…");
	}

	@Test
	void aNoticeWithNothingToSayIsRefused() {
		assertThatIllegalArgumentException().isThrownBy(() -> new Notice(NotificationKind.CASE_REPORTED,
				NotificationSubject.CASE, RECORD, "IT-2026-0042", "   "));
		assertThatIllegalArgumentException().isThrownBy(
				() -> new Notice(NotificationKind.CASE_REPORTED, NotificationSubject.CASE, RECORD, null, "Something."));
		assertThatNullPointerException().isThrownBy(() -> new Notice(NotificationKind.CASE_REPORTED,
				NotificationSubject.CASE, null, "IT-2026-0042", "Something."));
	}

	@Test
	void remindersAreTheKindsThatSaySomethingIsWaiting() {
		assertThat(NotificationKind.values()).filteredOn(NotificationKind::isReminder)
			.containsExactlyInAnyOrder(NotificationKind.CASE_STALE, NotificationKind.TRANSFER_NOT_RECEIVED,
					NotificationKind.ACTION_DUE_SOON, NotificationKind.ACTION_OVERDUE,
					NotificationKind.PROCUREMENT_DECISION_WAITING, NotificationKind.PROCUREMENT_ORDER_OVERDUE,
					NotificationKind.WARRANTY_ENDING);
	}

}
