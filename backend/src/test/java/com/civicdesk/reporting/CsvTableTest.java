package com.civicdesk.reporting;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CsvTableTest {

	@Test
	void rowsEndTheWaySpreadsheetsExpectAndNumbersAreWrittenPlainly() {
		CsvTable table = new CsvTable("Group", "Item", "Assets", "Purchase value").row("Category", "Laptop", 12L,
				new BigDecimal("1250000.50"));

		assertThat(table.text()).isEqualTo("Group,Item,Assets,Purchase value\r\nCategory,Laptop,12,1250000.50\r\n");
	}

	@Test
	void anEmptyCellStaysEmpty() {
		assertThat(new CsvTable("A", "B", "C").row("x", null, 3).text()).isEqualTo("A,B,C\r\nx,,3\r\n");
	}

	@Test
	void whatHoldsACommaAQuoteOrALineBreakIsQuoted() {
		CsvTable table = new CsvTable("Item").row("Finance, Accounts")
			.row("The \"old\" store")
			.row("two\nlines")
			.row(" padded ");

		assertThat(table.text()).isEqualTo("Item\r\n\"Finance, Accounts\"\r\n\"The \"\"old\"\" store\"\r\n"
				+ "\"two\nlines\"\r\n\" padded \"\r\n");
	}

	@Test
	void aNameThatLooksLikeAFormulaIsNotRunByTheSpreadsheet() {
		CsvTable table = new CsvTable("Item").row("=HYPERLINK(\"http://evil.test\",\"Pay\")")
			.row("+94 11 2345678")
			.row("-cmd")
			.row("@SUM(A1)")
			.row("Stores = Unit 2");

		assertThat(table.text()).isEqualTo("Item\r\n\"'=HYPERLINK(\"\"http://evil.test\"\",\"\"Pay\"\")\"\r\n"
				+ "'+94 11 2345678\r\n'-cmd\r\n'@SUM(A1)\r\nStores = Unit 2\r\n");
	}

	@Test
	void aNegativeNumberIsANumberAndNotAFormula() {
		assertThat(new CsvTable("Change").row(-3).row(new BigDecimal("-12.50")).text())
			.isEqualTo("Change\r\n-3\r\n-12.50\r\n");
	}

	@Test
	void theFileSaysItIsUtf8SoThatSinhalaAndTamilNamesOpenCorrectly() {
		byte[] bytes = new CsvTable("Department").row("පරිපාලන").row("நிர்வாகம்").bytes();

		assertThat(bytes).startsWith((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
		assertThat(new String(bytes, StandardCharsets.UTF_8)).endsWith("Department\r\nපරිපාලන\r\nநிர்வாகம்\r\n");
	}

	@Test
	void namesOfStagesAndKindsAreTurnedIntoWords() {
		assertThat(Words.of("AWAITING_APPROVAL")).isEqualTo("Awaiting approval");
		assertThat(Words.of("PRINTER")).isEqualTo("Printer");
	}

}
