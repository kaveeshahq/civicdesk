package com.civicdesk.reporting;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LedgerTest {

	@Test
	void numbersAreAddedUpUnderTheirKeyColumnByColumn() {
		Ledger<String> ledger = new Ledger<>(2);
		ledger.add("PRINTER", 0, 2);
		ledger.add("LAPTOP", 0, 1);
		ledger.add("PRINTER", 0, 3);
		ledger.add("PRINTER", 1, 4);

		assertThat(ledger.keys()).containsExactly("PRINTER", "LAPTOP");
		assertThat(ledger.count("PRINTER", 0)).isEqualTo(5);
		assertThat(ledger.count("PRINTER", 1)).isEqualTo(4);
		assertThat(ledger.count("LAPTOP", 1)).isZero();
		assertThat(ledger.count("SCANNER", 0)).isZero();
	}

	@Test
	void whatHasNoKeyIsAddedUpTooUnderNone() {
		Ledger<String> ledger = new Ledger<>(1);
		ledger.add(null, 0, 2);
		ledger.add(null, 0, 1);
		ledger.add(null, new BigDecimal("10.50"));
		ledger.add(null, new BigDecimal("4.50"));

		assertThat(ledger.keys()).containsExactly((String) null);
		assertThat(ledger.count(null, 0)).isEqualTo(3);
		assertThat(ledger.amount(null)).isEqualByComparingTo("15.00");
		assertThat(ledger.amount("LAPTOP")).isEqualByComparingTo("0");
	}

}
