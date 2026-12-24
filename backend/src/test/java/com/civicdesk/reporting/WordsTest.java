package com.civicdesk.reporting;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WordsTest {

	@Test
	void namesOfStagesAndKindsAreTurnedIntoWords() {
		assertThat(Words.of("AWAITING_APPROVAL")).isEqualTo("Awaiting approval");
		assertThat(Words.of("PRINTER")).isEqualTo("Printer");
	}

}
