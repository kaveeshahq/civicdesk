package com.civicdesk.correspondence;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import com.civicdesk.shared.error.DomainException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Which files are accepted as the scanned copy of a letter, and what they are called. */
class LetterFileTest {

	private static final UUID LETTER = UUID.randomUUID();

	private static final UUID OFFICER = UUID.randomUUID();

	private static final String KEY = "institutions/a/letters/b/c";

	static final byte[] PDF = "%PDF-1.7\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

	static final byte[] JPEG = bytes(0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00);

	static final byte[] PNG = bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D);

	static byte[] bytes(int... values) {
		byte[] bytes = new byte[values.length];
		for (int i = 0; i < values.length; i++) {
			bytes[i] = (byte) values[i];
		}
		return bytes;
	}

	private static LetterFile file(String name, byte[] content) {
		return LetterFile.of(LETTER, name, content, KEY, OFFICER);
	}

	private static void assertRefused(ThrowingCallable attempt, String code) {
		assertThatThrownBy(attempt).isInstanceOfSatisfying(DomainException.class,
				(ex) -> assertThat(ex.code()).isEqualTo(code));
	}

	@Test
	void aFileIsDescribedFromItsContent() {
		LetterFile file = file("BOR-IT-2026-118.pdf", PDF);

		assertThat(file.getLetterId()).isEqualTo(LETTER);
		assertThat(file.getFileName()).isEqualTo("BOR-IT-2026-118.pdf");
		assertThat(file.getContentType()).isEqualTo("application/pdf");
		assertThat(file.getSizeBytes()).isEqualTo(PDF.length);
		assertThat(file.getSha256()).hasSize(64).matches("[0-9a-f]+");
		assertThat(file.getStorageKey()).isEqualTo(KEY);
		assertThat(file.getUploadedBy()).isEqualTo(OFFICER);
		assertThat(file.isWithdrawn()).isFalse();
		assertThat(file.described()).isEqualTo("BOR-IT-2026-118.pdf (PDF, " + PDF.length + " bytes)");
	}

	@Test
	void theSameContentAlwaysHasTheSameFingerprintAndDifferentContentADifferentOne() {
		assertThat(file("a.pdf", PDF).getSha256()).isEqualTo(file("b.pdf", PDF.clone()).getSha256());
		assertThat(file("a.pdf", PDF).getSha256()).isNotEqualTo(file("a.png", PNG).getSha256());
		// What the sha256sum command prints for the same bytes.
		assertThat(file("a.pdf", PDF).getSha256())
			.isEqualTo("904636248025ad20fb9c6bd8b700179a2a42edb5df3636e926c7e09055ee3f75");
	}

	@Test
	void whatAFileIsDependsOnItsContentAndNotOnItsName() {
		assertThat(file("photo.pdf", PNG).getContentType()).isEqualTo("image/png");
		assertThat(file("photo.pdf", PNG).getFileName()).isEqualTo("photo.png");
		assertThat(file("scan.jpeg", JPEG).getContentType()).isEqualTo("image/jpeg");
		assertThat(file("scan.jpeg", JPEG).getFileName()).isEqualTo("scan.jpg");
		assertThat(file("letter", PDF).getFileName()).isEqualTo("letter.pdf");
	}

	@Test
	void anythingThatIsNotAPdfJpegOrPngIsRefusedWhateverItIsCalled() {
		byte[] text = "Just some text".getBytes(StandardCharsets.UTF_8);
		byte[] program = bytes(0x4D, 0x5A, 0x90, 0x00, 0x03);
		byte[] zip = bytes(0x50, 0x4B, 0x03, 0x04, 0x14);
		byte[] almostPdf = "%PDF".getBytes(StandardCharsets.US_ASCII);
		byte[] pdfFurtherIn = " %PDF-1.7".getBytes(StandardCharsets.US_ASCII);

		assertRefused(() -> file("notes.pdf", text), "file.type-not-allowed");
		assertRefused(() -> file("setup.png", program), "file.type-not-allowed");
		assertRefused(() -> file("letter.docx", zip), "file.type-not-allowed");
		assertRefused(() -> file("short.pdf", almostPdf), "file.type-not-allowed");
		assertRefused(() -> file("shifted.pdf", pdfFurtherIn), "file.type-not-allowed");
	}

	@Test
	void anEmptyFileIsRefused() {
		assertRefused(() -> file("empty.pdf", new byte[0]), "file.empty");
	}

	@Test
	void aFileOfExactlyTenMegabytesIsAcceptedAndOneByteMoreIsNot() {
		byte[] largest = new byte[(int) LetterFile.MAX_SIZE_BYTES];
		System.arraycopy(PDF, 0, largest, 0, PDF.length);
		byte[] tooLarge = new byte[(int) LetterFile.MAX_SIZE_BYTES + 1];
		System.arraycopy(PDF, 0, tooLarge, 0, PDF.length);

		assertThat(file("big.pdf", largest).getSizeBytes()).isEqualTo(10_485_760);
		assertThat(file("big.pdf", largest).described()).isEqualTo("big.pdf (PDF, 10 MB)");
		assertRefused(() -> file("bigger.pdf", tooLarge), "file.too-large");
		assertThatThrownBy(() -> file("bigger.pdf", tooLarge)).hasMessageContaining("10 MB");
	}

	@ParameterizedTest
	@CsvSource({ "0, 0 bytes", "1023, 1023 bytes", "1024, 1 KB", "348160, 340 KB", "1048576, 1 MB", "1258291, 1.2 MB",
			"10485760, 10 MB" })
	void sizesAreSaidTheWayPeopleSayThem(long bytes, String expected) {
		assertThat(LetterFile.size(bytes)).isEqualTo(expected);
	}

	@Test
	void aFileIsWithdrawnOnceWithAReason() {
		LetterFile file = file("wrong-letter.pdf", PDF);
		UUID admin = UUID.randomUUID();
		Instant now = Instant.parse("2026-12-19T04:30:00Z");

		file.withdraw("  Scan of a different letter.  ", admin, now);

		assertThat(file.isWithdrawn()).isTrue();
		assertThat(file.getWithdrawnReason()).isEqualTo("Scan of a different letter.");
		assertThat(file.getWithdrawnBy()).isEqualTo(admin);
		assertThat(file.getWithdrawnAt()).isEqualTo(now);
		assertRefused(() -> file.withdraw("Again", admin, now), "letter.file-withdrawn");
		assertRefused(file::requireNotWithdrawn, "letter.file-withdrawn");
		assertThat(file.getWithdrawnReason()).isEqualTo("Scan of a different letter.");
	}

	@Test
	void withdrawingNeedsAReason() {
		LetterFile file = file("scan.pdf", PDF);

		assertThatThrownBy(() -> file.withdraw("   ", OFFICER, Instant.now()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(file.isWithdrawn()).isFalse();
	}

}
