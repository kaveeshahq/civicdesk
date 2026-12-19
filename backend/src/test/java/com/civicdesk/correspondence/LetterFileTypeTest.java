package com.civicdesk.correspondence;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** How the kind of an uploaded file is recognised, and how its name is made safe to keep. */
class LetterFileTypeTest {

	@Test
	void eachKindIsRecognisedByHowItsContentBegins() {
		assertThat(LetterFileType.detect(LetterFileTest.PDF)).contains(LetterFileType.PDF);
		assertThat(LetterFileType.detect(LetterFileTest.JPEG)).contains(LetterFileType.JPEG);
		assertThat(LetterFileType.detect(LetterFileTest.PNG)).contains(LetterFileType.PNG);
		assertThat(LetterFileType.detect(new byte[0])).isEmpty();
		assertThat(LetterFileType.detect(LetterFileTest.bytes(0xFF, 0xD8))).isEmpty();
		assertThat(LetterFileType.detect(LetterFileTest.bytes(0x47, 0x49, 0x46, 0x38, 0x39, 0x61))).isEmpty();
	}

	private static String pdfNamed(String uploadedAs) {
		return LetterFileType.PDF.fileName(uploadedAs);
	}

	@Test
	void anOrdinaryNameIsKeptAsItIs() {
		assertThat(pdfNamed("BOR-IT-2026-118.pdf")).isEqualTo("BOR-IT-2026-118.pdf");
		assertThat(pdfNamed("Letter to Polonnaruwa (signed).pdf")).isEqualTo("Letter to Polonnaruwa (signed).pdf");
		assertThat(pdfNamed("v1.2 final.pdf")).isEqualTo("v1.2 final.pdf");
	}

	@Test
	void theEndingAlwaysMatchesWhatTheFileIs() {
		assertThat(pdfNamed("scan.PDF")).isEqualTo("scan.pdf");
		assertThat(pdfNamed("scan")).isEqualTo("scan.pdf");
		assertThat(pdfNamed("scan.jpeg")).isEqualTo("scan.pdf");
		assertThat(pdfNamed("scan.exe")).isEqualTo("scan.exe.pdf");
		assertThat(pdfNamed("scan.pdf.")).isEqualTo("scan.pdf");
		assertThat(LetterFileType.JPEG.fileName("photo.JPEG")).isEqualTo("photo.jpg");
		assertThat(LetterFileType.PNG.fileName("photo.pdf")).isEqualTo("photo.png");
	}

	@Test
	void onlyTheNameIsKeptOfAPath() {
		assertThat(pdfNamed("C:\\Users\\Nimal\\Desktop\\scan.pdf")).isEqualTo("scan.pdf");
		assertThat(pdfNamed("/var/tmp/scan.pdf")).isEqualTo("scan.pdf");
		assertThat(pdfNamed("../../etc/passwd")).isEqualTo("passwd.pdf");
		assertThat(pdfNamed("folder/")).isEqualTo("scan.pdf");
	}

	@Test
	void charactersAFileSystemGivesMeaningToAreReplaced() {
		assertThat(pdfNamed("what?.pdf")).isEqualTo("what_.pdf");
		assertThat(pdfNamed("a<b>c:d|e*f\"g.pdf")).isEqualTo("a_b_c_d_e_f_g.pdf");
	}

	@Test
	void spacesAreTidiedAndANameDoesNotBeginOrEndWithDotsOrSpaces() {
		assertThat(pdfNamed("  two   spaces .pdf")).isEqualTo("two spaces.pdf");
		assertThat(pdfNamed("tab\there.pdf")).isEqualTo("tab here.pdf");
		assertThat(pdfNamed("no\u00A0break.pdf")).isEqualTo("no break.pdf");
		assertThat(pdfNamed("...hidden.pdf")).isEqualTo("hidden.pdf");
		assertThat(pdfNamed(". . scan . .")).isEqualTo("scan.pdf");
	}

	@Test
	void aNameWithNothingUsableInItIsReplacedByAPlainOne() {
		assertThat(pdfNamed(null)).isEqualTo("scan.pdf");
		assertThat(pdfNamed("")).isEqualTo("scan.pdf");
		assertThat(pdfNamed("   ")).isEqualTo("scan.pdf");
		assertThat(pdfNamed("...")).isEqualTo("scan.pdf");
		assertThat(pdfNamed(".pdf")).isEqualTo("scan.pdf");
		assertThat(LetterFileType.JPEG.fileName("")).isEqualTo("scan.jpg");
		assertThat(LetterFileType.PNG.fileName(null)).isEqualTo("scan.png");
	}

	@Test
	void namesInSinhalaAndTamilAreKeptWhole() {
		// "Sri Lanka" needs a zero-width joiner to be spelled correctly in Sinhala.
		String sinhala = "\u0DC1\u0DCA\u200D\u0DBB\u0DD3 \u0DBD\u0D82\u0D9A\u0DCF \u0DBD\u0DD2\u0DB4\u0DD2\u0DBA";
		String tamil = "\u0B95\u0B9F\u0BBF\u0BA4\u0BAE\u0BCD";

		assertThat(LetterFileType.PDF.fileName(sinhala + ".pdf")).isEqualTo(sinhala + ".pdf");
		assertThat(LetterFileType.PNG.fileName(tamil + ".PNG")).isEqualTo(tamil + ".png");
	}

	@Test
	void invisibleCharactersThatCouldDisguiseANameAreRemoved() {
		// A right-to-left override makes "scan\u202Efdp.exe" display as "scanexe.pdf".
		assertThat(LetterFileType.PDF.fileName("scan\u202Efdp.exe")).isEqualTo("scanfdp.exe.pdf");
		assertThat(LetterFileType.PDF.fileName("sc\u0000an\u0007.pdf")).isEqualTo("scan.pdf");
		assertThat(LetterFileType.PDF.fileName("\uFEFFscan.pdf")).isEqualTo("scan.pdf");
		assertThat(LetterFileType.PDF.fileName("line\r\nbreak.pdf")).isEqualTo("line break.pdf");
	}

	@Test
	void aVeryLongNameIsCutToFit() {
		String name = LetterFileType.PDF.fileName("x".repeat(400) + ".pdf");

		assertThat(name).isEqualTo("x".repeat(200) + ".pdf");
		// Cut between characters, never through the middle of one that takes two code units.
		String emoji = "\uD83D\uDCC4";
		assertThat(LetterFileType.PDF.fileName(emoji.repeat(300))).isEqualTo(emoji.repeat(200) + ".pdf");
	}

	@Test
	void eachKindHasItsContentTypeAndItsWordForPeople() {
		assertThat(LetterFileType.PDF.mediaType()).isEqualTo("application/pdf");
		assertThat(LetterFileType.JPEG.mediaType()).isEqualTo("image/jpeg");
		assertThat(LetterFileType.PNG.mediaType()).isEqualTo("image/png");
		assertThat(LetterFileType.labelOf("image/jpeg")).isEqualTo("JPEG image");
	}

}
