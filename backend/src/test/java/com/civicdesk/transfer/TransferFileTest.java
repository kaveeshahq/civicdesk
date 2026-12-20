package com.civicdesk.transfer;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import com.civicdesk.TestScans;
import com.civicdesk.shared.error.DomainException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A scan that belongs to a transfer. Which files are accepted is decided by the rules every scan
 * follows, tested on their own; this is about what a transfer's file adds to them.
 */
class TransferFileTest {

	private static final UUID TRANSFER = UUID.randomUUID();

	private static final UUID OFFICER = UUID.randomUUID();

	private static final String KEY = "institutions/a/transfers/b/c";

	private static TransferFile file(String name, byte[] content) {
		return TransferFile.of(TRANSFER, name, content, KEY, OFFICER);
	}

	private static void assertRefused(ThrowingCallable attempt, String code) {
		assertThatThrownBy(attempt).isInstanceOfSatisfying(DomainException.class,
				(ex) -> assertThat(ex.code()).isEqualTo(code));
	}

	@Test
	void aFileIsDescribedFromItsContentAndBelongsToItsTransfer() {
		TransferFile file = file("handover-note.jpeg", TestScans.JPEG);

		assertThat(file.getTransferId()).isEqualTo(TRANSFER);
		// Named after what it is, not after what it was called.
		assertThat(file.getFileName()).isEqualTo("handover-note.jpg");
		assertThat(file.getContentType()).isEqualTo("image/jpeg");
		assertThat(file.getSizeBytes()).isEqualTo(TestScans.JPEG.length);
		assertThat(file.getSha256()).hasSize(64).matches("[0-9a-f]+");
		assertThat(file.getStorageKey()).isEqualTo(KEY);
		assertThat(file.getUploadedBy()).isEqualTo(OFFICER);
		assertThat(file.isWithdrawn()).isFalse();
		assertThat(file.described()).isEqualTo("handover-note.jpg (JPEG image, " + TestScans.JPEG.length + " bytes)");
	}

	@Test
	void theRulesForScansApplyToATransfersFiles() {
		byte[] text = "Just some text".getBytes(StandardCharsets.UTF_8);

		assertRefused(() -> file("note.pdf", text), "file.type-not-allowed");
		assertRefused(() -> file("empty.pdf", new byte[0]), "file.empty");
	}

	@Test
	void aFileIsWithdrawnOnceWithAReason() {
		TransferFile file = file("wrong-note.pdf", TestScans.PDF);
		UUID admin = UUID.randomUUID();
		Instant now = Instant.parse("2026-12-20T04:30:00Z");

		file.withdraw("  Note of a different transfer.  ", admin, now);

		assertThat(file.isWithdrawn()).isTrue();
		assertThat(file.getWithdrawnReason()).isEqualTo("Note of a different transfer.");
		assertThat(file.getWithdrawnBy()).isEqualTo(admin);
		assertThat(file.getWithdrawnAt()).isEqualTo(now);
		assertRefused(() -> file.withdraw("Again", admin, now), "transfer.file-withdrawn");
		assertRefused(file::requireNotWithdrawn, "transfer.file-withdrawn");
		assertThat(file.getWithdrawnReason()).isEqualTo("Note of a different transfer.");
	}

	@Test
	void withdrawingNeedsAReason() {
		TransferFile file = file("scan.pdf", TestScans.PDF);

		assertThatThrownBy(() -> file.withdraw("   ", OFFICER, Instant.now()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(file.isWithdrawn()).isFalse();
	}

}
