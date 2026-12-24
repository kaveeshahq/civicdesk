package com.civicdesk.shared.audit;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class AuditEntryTest {

	private static final UUID RECORD = UUID.randomUUID();

	private static final UUID ACTOR = UUID.randomUUID();

	private enum Did {

		STATUS_CHANGED, REPORTED

	}

	@Test
	void theSummaryIsTheActionInWordsFollowedByWhatThereIsToAdd() {
		AuditEntry entry = AuditEntry.of(AuditArea.CASE, Did.STATUS_CHANGED, RECORD, "IT-2026-0001",
				"  Reported to In progress  ", ACTOR);

		assertThat(entry.action()).isEqualTo("STATUS_CHANGED");
		assertThat(entry.summary()).isEqualTo("Status changed: Reported to In progress");
		assertThat(entry.subjectId()).isEqualTo(RECORD);
		assertThat(entry.reference()).isEqualTo("IT-2026-0001");
		assertThat(entry.actor()).isEqualTo(ACTOR);
	}

	@Test
	void withNothingToAddTheSummaryIsTheActionAlone() {
		assertThat(AuditEntry.of(AuditArea.CASE, Did.REPORTED, RECORD, "IT-2026-0001", null, ACTOR).summary())
			.isEqualTo("Reported");
		assertThat(AuditEntry.of(AuditArea.CASE, Did.REPORTED, RECORD, "IT-2026-0001", "   ", ACTOR).summary())
			.isEqualTo("Reported");
	}

	@Test
	void anActionNeedsNoEnumAndNoRecord() {
		AuditEntry entry = AuditEntry.of(AuditArea.REPORT, "REPORT_DOWNLOADED", null, "cases", "cases, Finance", ACTOR);

		assertThat(entry.summary()).isEqualTo("Report downloaded: cases, Finance");
		assertThat(entry.subjectId()).isNull();
	}

	@Test
	void theActorMayBeMissingButNotWhatHappened() {
		assertThat(AuditEntry.of(AuditArea.MEMBER, "INVITED", RECORD, "a@b.lk", "Somebody", null).actor()).isNull();
		assertThatNullPointerException()
			.isThrownBy(() -> new AuditEntry(AuditArea.MEMBER, "INVITED", RECORD, null, null, ACTOR));
		assertThatNullPointerException().isThrownBy(() -> new AuditEntry(null, "INVITED", RECORD, null, "x", ACTOR));
	}

	@Test
	void namesInCapitalsAreTurnedIntoWords() {
		assertThat(AuditEntry.words("AWAITING_APPROVAL")).isEqualTo("Awaiting approval");
		assertThat(AuditEntry.words(Did.REPORTED)).isEqualTo("Reported");
		assertThat(AuditEntry.words("")).isEmpty();
	}

}
