package com.civicdesk.procurement;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What a quotation says.
 *
 * @param supplierReference the number the supplier put on it, if any
 * @param quotedOn the day the supplier made the offer
 * @param amount the whole offer, in rupees
 * @param validUntil the last day the offer stands, if the supplier said
 */
record QuotationDetails(String supplier, String supplierReference, LocalDate quotedOn, BigDecimal amount,
		LocalDate validUntil, String note) {
}
