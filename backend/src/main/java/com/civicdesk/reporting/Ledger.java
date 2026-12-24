package com.civicdesk.reporting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Adds numbers up under keys: so many opened, closed and open per category, say. Each key has
 * a few columns of counts and one amount of money. A key may be {@code null}, for "none".
 *
 * @param <K> what the numbers are added up by
 */
final class Ledger<K> {

	private final int columns;

	private final Map<K, long[]> counts = new LinkedHashMap<>();

	private final Map<K, BigDecimal> amounts = new LinkedHashMap<>();

	Ledger(int columns) {
		this.columns = columns;
	}

	void add(K key, int column, long count) {
		this.counts.computeIfAbsent(key, (unused) -> new long[this.columns])[column] += count;
	}

	void add(K key, BigDecimal amount) {
		this.counts.computeIfAbsent(key, (unused) -> new long[this.columns]);
		this.amounts.merge(key, amount, BigDecimal::add);
	}

	long count(K key, int column) {
		long[] row = this.counts.get(key);
		return (row != null) ? row[column] : 0;
	}

	/** The money added up under a key, in rupees and cents. */
	BigDecimal amount(K key) {
		return money(this.amounts.getOrDefault(key, BigDecimal.ZERO));
	}

	/** An amount the way every report gives it: with two decimals, also when it is nothing. */
	static BigDecimal money(BigDecimal amount) {
		return amount.setScale(2, RoundingMode.HALF_UP);
	}

	/** Every key something was added under, in the order they first came up. */
	List<K> keys() {
		return new ArrayList<>(this.counts.keySet());
	}

}
