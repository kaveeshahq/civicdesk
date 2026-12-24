package com.civicdesk.shared.csv;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * A table written out as CSV, the way spreadsheet programs expect it: UTF-8 with a mark at the
 * start so that Sinhala and Tamil names open correctly, one line per row, and quotes around
 * anything that holds a comma, a quote or a line break.
 *
 * <p>Words that begin like a formula ({@code =}, {@code +}, {@code -}, {@code @}) get an
 * apostrophe in front. Names in such a table were typed by people, and a spreadsheet would
 * otherwise run a department called {@code =HYPERLINK(...)} as a formula.
 */
public final class CsvTable {

	private static final String BYTE_ORDER_MARK = "\uFEFF";

	private final List<List<Object>> rows = new ArrayList<>();

	public CsvTable(String... header) {
		this.rows.add(List.of((Object[]) header));
	}

	/** Adds a row. An empty cell is given as {@code null}. */
	public CsvTable row(Object... cells) {
		List<Object> row = new ArrayList<>(cells.length);
		for (Object cell : cells) {
			row.add(cell);
		}
		this.rows.add(row);
		return this;
	}

	public String text() {
		StringBuilder text = new StringBuilder();
		for (List<Object> row : this.rows) {
			for (int i = 0; i < row.size(); i++) {
				if (i > 0) {
					text.append(',');
				}
				text.append(cell(row.get(i)));
			}
			text.append("\r\n");
		}
		return text.toString();
	}

	public byte[] bytes() {
		return (BYTE_ORDER_MARK + text()).getBytes(StandardCharsets.UTF_8);
	}

	private static String cell(Object value) {
		if (value == null) {
			return "";
		}
		if (value instanceof BigDecimal number) {
			return number.toPlainString();
		}
		if (value instanceof Number) {
			return value.toString();
		}
		String words = value.toString();
		if (!words.isEmpty() && "=+-@\t\r".indexOf(words.charAt(0)) >= 0) {
			words = "'" + words;
		}
		boolean quote = words.contains(",") || words.contains("\"") || words.contains("\n") || words.contains("\r")
				|| !words.equals(words.strip());
		return quote ? "\"" + words.replace("\"", "\"\"") + "\"" : words;
	}

}
