package com.civicdesk.audit;

import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import com.civicdesk.shared.audit.PlatformAuditAction;
import com.civicdesk.shared.audit.PlatformAuditEntry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AuditEventTest {

	private static final Instant NOW = Instant.parse("2026-12-24T04:00:00Z");

	@Test
	void aLineThatIsTooLongIsShortenedAndNeverRefused() {
		String endless = "word ".repeat(400);
		AuditEvent event = AuditEvent.of(new AuditEntry(AuditArea.CASE, "COMMENT", UUID.randomUUID(), "IT-2026-0001",
				endless, UUID.randomUUID()), NOW);

		assertThat(event.getSummary()).hasSizeLessThanOrEqualTo(AuditEvent.SUMMARY_LENGTH).endsWith("word\u2026");
		assertThat(event.getOccurredAt()).isEqualTo(NOW);
	}

	@Test
	void whatFitsIsKeptAsItIsApartFromSpacesAround() {
		AuditEvent event = AuditEvent.of(new AuditEntry(AuditArea.MEMBER, "SUSPENDED", UUID.randomUUID(),
				"  sunil@bor.lk ", "  Suspended: Sunil Fernando ", null), NOW);

		assertThat(event.getSummary()).isEqualTo("Suspended: Sunil Fernando");
		assertThat(event.getSubjectReference()).isEqualTo("sunil@bor.lk");
		assertThat(event.getActor()).isNull();
	}

	@Test
	void anEmptyReferenceIsNoReference() {
		AuditEvent event = AuditEvent.of(new AuditEntry(AuditArea.REPORT, "REPORT_DOWNLOADED", null, "  ",
				"Report downloaded", UUID.randomUUID()), NOW);

		assertThat(event.getSubjectReference()).isNull();
		assertThat(event.getSubjectId()).isNull();
	}

	@Test
	void aPlatformLineKeepsItsSubjectAndAddress() {
		UUID account = UUID.randomUUID();
		PlatformAuditEvent event = PlatformAuditEvent.of(PlatformAuditEntry.account(PlatformAuditAction.SIGNED_IN,
				account, account, "kamala@bor.lk", "Signed in", "203.0.113.7"), NOW);

		assertThat(event.getActor()).isEqualTo(account);
		assertThat(event.getSubjectType()).isEqualTo(PlatformAuditEntry.SubjectType.ACCOUNT);
		assertThat(event.getSubjectReference()).isEqualTo("kamala@bor.lk");
		assertThat(event.getIpAddress()).isEqualTo("203.0.113.7");
	}

	@Test
	void aFailedSignInForNoAccountNamesNobody() {
		PlatformAuditEvent event = PlatformAuditEvent.of(PlatformAuditEntry.account(PlatformAuditAction.SIGN_IN_FAILED,
				null, null, "typed@by.mistake", "Sign-in failed for an address that has no account", "203.0.113.7"),
				NOW);

		assertThat(event.getActor()).isNull();
		assertThat(event.getSubjectType()).isNull();
		assertThat(event.getSubjectId()).isNull();
		assertThat(event.getSubjectReference()).isNull();
	}

}
