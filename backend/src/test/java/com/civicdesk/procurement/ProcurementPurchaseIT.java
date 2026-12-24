package com.civicdesk.procurement;

import java.util.UUID;

import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.JoinedMember;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What becomes of an approved procurement request, end to end: ordering it, receiving what was
 * ordered, entering what arrived in the asset register, and closing it. Covers who may do
 * this, what the case and the asset are told, that one institution's requests stay out of every
 * other institution's reach, and that the database holds the same rules.
 */
class ProcurementPurchaseIT extends ProcurementProgressScenario {

	private static final String TWO_LINES = """
			[{"description": "Laptop, 14 inch, 16 GB", "quantity": 2, "estimatedUnitPrice": 310000},
			 {"description": "Office suite licence", "quantity": 2, "estimatedUnitPrice": 42000.50}]""";

	private ResultActions enter(MockHttpSession session, String url, String body) throws Exception {
		return as(session, post(url + "/assets").content(body));
	}

	// --- ordering, receiving, closing -------------------------------------------------------

	@Test
	void anApprovedRequestIsOrderedThenReceivedThenClosed() throws Exception {
		String waiting = handedIn("Not approved yet");
		order(this.officer.session(), waiting, "PO/2026/118", TODAY, null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.invalid-status-transition"));

		String url = approved("Replacement printer");
		order(this.officer.session(), url, null, TODAY, null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		order(this.officer.session(), url, "PO/2026/118", null, null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		order(this.officer.session(), url, "PO/2026/118", TODAY.plusDays(1), null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.order-date-in-future"));
		order(this.officer.session(), url, "PO/2026/118", TODAY.minusDays(3), TODAY.minusDays(4))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.expected-before-order"));
		// Nothing arrives before it is ordered.
		receive(this.officer.session(), url, TODAY, null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.invalid-status-transition"));

		order(this.officer.session(), url, "  PO/2026/118  ", TODAY.minusDays(3), TODAY.plusDays(4))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("ORDERED"))
			.andExpect(jsonPath("$.order.reference").value("PO/2026/118"))
			.andExpect(jsonPath("$.order.orderedOn").value(TODAY.minusDays(3).toString()))
			.andExpect(jsonPath("$.order.expectedOn").value(TODAY.plusDays(4).toString()))
			.andExpect(jsonPath("$.receipt").doesNotExist())
			.andExpect(jsonPath("$.nextStatuses", contains("RECEIVED", "CANCELLED")));
		order(this.officer.session(), url, "PO/2026/119", TODAY, null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.invalid-status-transition"));

		receive(this.officer.session(), url, null, null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		receive(this.officer.session(), url, TODAY.plusDays(1), null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.receipt-date-in-future"));
		receive(this.officer.session(), url, TODAY.minusDays(4), null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.receipt-before-order"));
		// Closing is for what has arrived.
		move(this.officer.session(), url, "CLOSED", "Done").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.invalid-status-transition"));

		asOfficer(post(url + "/receipt").content("""
				{"receivedOn": "%s", "reference": " GRN-0457 ", "note": "One box, seal unbroken."}
				""".formatted(TODAY.minusDays(1)))).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RECEIVED"))
			.andExpect(jsonPath("$.receipt.receivedOn").value(TODAY.minusDays(1).toString()))
			.andExpect(jsonPath("$.receipt.reference").value("GRN-0457"))
			.andExpect(jsonPath("$.nextStatuses", contains("CLOSED")));

		move(this.officer.session(), url, "CLOSED", " ").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.note-required"));
		move(this.officer.session(), url, "CLOSED", "Installed in the Administration office.")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CLOSED"))
			.andExpect(jsonPath("$.closingNote").value("Installed in the Administration office."))
			.andExpect(jsonPath("$.nextStatuses").isEmpty());

		asOfficer(get(url + "/timeline")).andExpect(jsonPath("$.content[-3].toStatus").value("ORDERED"))
			.andExpect(jsonPath("$.content[-3].note").value("Order PO/2026/118, placed with Lanka Computers on "
					+ TODAY.minusDays(3) + ", expected by " + TODAY.plusDays(4)))
			.andExpect(jsonPath("$.content[-2].toStatus").value("RECEIVED"))
			.andExpect(jsonPath("$.content[-2].note")
				.value("Arrived on " + TODAY.minusDays(1) + " with GRN-0457. One box, seal unbroken."))
			.andExpect(jsonPath("$.content[-1].toStatus").value("CLOSED"))
			.andExpect(jsonPath("$.content[-1].note").value("Installed in the Administration office."));

		// A closed request is final.
		move(this.officer.session(), url, "CANCELLED", "Too late").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.invalid-status-transition"));
		enter(this.officer.session(), url, """
				{"lineNumber": 1, "category": "PRINTER", "locationId": "%s"}
				""".formatted(location(this.a))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.closed"));
		// The stages that carry more than a note are not reached through the status request.
		for (String stage : new String[] { "DEPARTMENT_APPROVED", "APPROVED", "REJECTED", "ORDERED", "RECEIVED" }) {
			move(this.officer.session(), waiting, stage, "Skip the queue").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("procurement.status-has-own-request"));
		}
	}

	// --- entering what arrived in the asset register ----------------------------------------

	@Test
	void whatArrivedIsEnteredInTheAssetRegisterUnderItsLine() throws Exception {
		String url = drafted(this.officer.session(), "Laptops for the new officers", this.administration, TWO_LINES,
				null);
		recommend(this.officer.session(), quoted(this.officer.session(), url, "Metro Office Systems", "698000", null),
				null)
			.andExpect(status().isOk());
		move(this.officer.session(), url, "SUBMITTED", null).andExpect(status().isOk());
		approve(this.manager.session(), url, null).andExpect(status().isOk());
		approve(admin(), url, null).andExpect(status().isOk());
		order(this.officer.session(), url, "PO/2026/120", TODAY.minusDays(5), null).andExpect(status().isOk());
		String store = location(this.a);

		// Nothing is entered before it is here.
		enter(this.officer.session(), url, """
				{"lineNumber": 1, "category": "LAPTOP", "locationId": "%s"}
				""".formatted(store)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.not-received"));
		receive(this.officer.session(), url, TODAY.minusDays(2), "INV-7781").andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(5));

		// The first laptop: only what the box says. The rest comes from the request.
		String first = enter(this.officer.session(), url, """
				{"lineNumber": 1, "category": "LAPTOP", "locationId": "%s", "serialNumber": " 5CD2301XYZ ",
				 "warrantyUntil": "%s"}
				""".formatted(store, TODAY.plusYears(3))).andExpect(status().isCreated())
			.andExpect(jsonPath("$.lineNumber").value(1))
			.andExpect(jsonPath("$.assetNumber", matchesPattern("AST-\\d{4}")))
			.andExpect(jsonPath("$.description").value("Laptop, 14 inch, 16 GB"))
			.andExpect(jsonPath("$.registeredBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.registeredAt", notNullValue()))
			.andReturn()
			.getResponse()
			.getContentAsString();
		String firstId = JsonPath.read(first, "$.id");
		String requestNumber = JsonPath.read(asOfficer(get(url)).andReturn().getResponse().getContentAsString(),
				"$.requestNumber");

		asOfficer(get(base(this.a) + "/assets/" + firstId)).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("IN_STORE"))
			.andExpect(jsonPath("$.condition").value("GOOD"))
			.andExpect(jsonPath("$.category").value("LAPTOP"))
			.andExpect(jsonPath("$.serialNumber").value("5CD2301XYZ"))
			.andExpect(jsonPath("$.location.id").value(store))
			.andExpect(jsonPath("$.supplier").value("Metro Office Systems"))
			.andExpect(jsonPath("$.purchasedOn").value(TODAY.minusDays(2).toString()))
			.andExpect(jsonPath("$.purchaseCost").value(310000.00))
			.andExpect(jsonPath("$.purchaseReference").value("PO/2026/120"))
			.andExpect(jsonPath("$.warrantyUntil").value(TODAY.plusYears(3).toString()));
		asOfficer(get(base(this.a) + "/assets/" + firstId + "/history"))
			.andExpect(jsonPath("$.content[0].type").value("REGISTERED"))
			.andExpect(jsonPath("$.content[0].note").value("Bought under " + requestNumber + " (order PO/2026/120)"));
		// The asset's story leads back to the request.
		asOfficer(get(base(this.a) + "/assets/" + firstId + "/service-history")).andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.kind == 'PROCUREMENT')].reference", contains(requestNumber)))
			.andExpect(jsonPath("$[?(@.kind == 'PROCUREMENT')].summary",
					contains("Bought under this request: Laptops for the new officers")));

		// The second, by the store keeper, saying more.
		JoinedMember storeKeeper = TestInstitutions.join(this.mockMvc, this.a, "ASSET_MANAGER");
		enter(storeKeeper.session(), url, """
				{"lineNumber": 1, "category": "LAPTOP", "description": "HP ProBook 440 G10", "locationId": "%s",
				 "serialNumber": "5CD2302ABC", "inventoryNumber": "BOR/IT/2026/044", "unitCost": 305500.75,
				 "notes": "Docking station in the same box"}
				""".formatted(store)).andExpect(status().isCreated())
			.andExpect(header().string("Location", matchesPattern(".*/assets/[0-9a-f-]{36}")))
			.andExpect(jsonPath("$.description").value("HP ProBook 440 G10"));

		// A line gives as many assets as it asked for.
		enter(this.officer.session(), url, """
				{"lineNumber": 1, "category": "LAPTOP", "locationId": "%s"}
				""".formatted(store)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.line-fully-registered"));
		enter(this.officer.session(), url, """
				{"lineNumber": 3, "category": "LAPTOP", "locationId": "%s"}
				""".formatted(store)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("procurement.item-not-found"));

		asManager(get(url)).andExpect(jsonPath("$.status").value("RECEIVED"))
			.andExpect(jsonPath("$.items[0].registeredCount").value(2))
			.andExpect(jsonPath("$.items[1].registeredCount").value(0))
			.andExpect(jsonPath("$.registeredAssets", hasSize(2)))
			.andExpect(jsonPath("$.registeredAssets[0].id").value(firstId))
			.andExpect(jsonPath("$.registeredAssets[0].lineNumber").value(1))
			.andExpect(jsonPath("$.registeredAssets[1].description").value("HP ProBook 440 G10"))
			.andExpect(jsonPath("$.registeredAssets[1].registeredBy.membershipId")
				.value(storeKeeper.membershipId().toString()))
			// What came of a request is part of what it shows, so its version moved with each.
			.andExpect(jsonPath("$.version").value(7));
		asOfficer(get(url + "/timeline")).andExpect(jsonPath("$.content[-2].type").value("ASSET_REGISTERED"))
			.andExpect(jsonPath("$.content[-2].note", matchesPattern("AST-\\d{4}: Laptop, 14 inch, 16 GB \\(line 1\\)")))
			.andExpect(jsonPath("$.content[-1].note", endsWith("HP ProBook 440 G10 (line 1)")));
	}

	@Test
	void theRegisterKeepsItsOwnRulesForWhatIsEnteredThisWay() throws Exception {
		String url = received("Replacement printer", "PO/2026/121");
		String store = location(this.a);
		String taken = "BOR/IT/2026/" + UUID.randomUUID().toString().substring(0, 6);
		asOfficer(post(base(this.a) + "/assets").content("""
				{"category": "MONITOR", "description": "An older monitor", "locationId": "%s", "inventoryNumber": "%s"}
				""".formatted(store, taken))).andExpect(status().isCreated());

		enter(this.officer.session(), url, """
				{"lineNumber": 1, "locationId": "%s"}
				""".formatted(store)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		enter(this.officer.session(), url, """
				{"lineNumber": 1, "category": "FURNITURE", "locationId": "%s"}
				""".formatted(store)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));
		enter(this.officer.session(), url, """
				{"lineNumber": 1, "category": "PRINTER", "locationId": "%s"}
				""".formatted(UUID.randomUUID())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("location.not-found"));
		// A location of another institution is no location at all.
		enter(this.officer.session(), url, """
				{"lineNumber": 1, "category": "PRINTER", "locationId": "%s"}
				""".formatted(location(this.b))).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("location.not-found"));
		enter(this.officer.session(), url, """
				{"lineNumber": 1, "category": "PRINTER", "locationId": "%s", "inventoryNumber": "%s"}
				""".formatted(store, taken)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.inventory-number-taken"));
		enter(this.officer.session(), url, """
				{"lineNumber": 1, "category": "PRINTER", "locationId": "%s", "warrantyUntil": "%s"}
				""".formatted(store, TODAY.minusDays(30))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("asset.warranty-before-purchase"));

		// None of the refused attempts left anything behind, so the one piece can still be entered.
		asOfficer(get(url)).andExpect(jsonPath("$.registeredAssets").isEmpty())
			.andExpect(jsonPath("$.items[0].registeredCount").value(0));
		enter(this.officer.session(), url, """
				{"lineNumber": 1, "category": "PRINTER", "locationId": "%s"}
				""".formatted(store)).andExpect(status().isCreated());
	}

	// --- who may ----------------------------------------------------------------------------

	@Test
	void orderingReceivingAndClosingIsForThoseWhoLookAfterProcurement() throws Exception {
		// The manager asked for this one herself; the administrator stood in for her department.
		String hers = drafted(this.manager.session(), "Two UPS units", null, ONE_ITEM, null);
		recommend(this.manager.session(), quoted(this.manager.session(), hers, "Metro Office Systems", "37000", null),
				null)
			.andExpect(status().isOk());
		move(this.manager.session(), hers, "SUBMITTED", null).andExpect(status().isOk());
		approve(admin(), hers, null).andExpect(status().isOk());
		// Until it has its final approval, it is still hers to give up. She does not.
		approve(admin(), hers, null).andExpect(status().isOk());
		JoinedMember staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember storeKeeper = TestInstitutions.join(this.mockMvc, this.a, "ASSET_MANAGER");
		String store = location(this.a);
		String asset = "{\"lineNumber\": 1, \"category\": \"UPS\", \"locationId\": \"" + store + "\"}";

		for (MockHttpSession session : new MockHttpSession[] { this.manager.session(), staff.session() }) {
			order(session, hers, "PO/2026/122", TODAY, null).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("auth.forbidden"));
			receive(session, hers, TODAY, null).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("auth.forbidden"));
			enter(session, hers, asset).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("auth.forbidden"));
		}
		// Once approved there is an order to answer for: she no longer cancels it herself.
		move(this.manager.session(), hers, "CANCELLED", "We found two in the store").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.change-not-allowed"));

		order(storeKeeper.session(), hers, "PO/2026/122", TODAY.minusDays(2), null).andExpect(status().isOk());
		receive(storeKeeper.session(), hers, TODAY.minusDays(1), null).andExpect(status().isOk());
		move(this.manager.session(), hers, "CLOSED", "Thank you").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("procurement.change-not-allowed"));
		enter(storeKeeper.session(), hers, asset).andExpect(status().isCreated());
		// She follows all of it.
		asManager(get(hers)).andExpect(jsonPath("$.status").value("RECEIVED"))
			.andExpect(jsonPath("$.registeredAssets", hasSize(1)));
		move(storeKeeper.session(), hers, "CLOSED", "Both units handed to Administration.").andExpect(status().isOk());

		// An approved or ordered request can still be given up, with the reason; not one that arrived.
		String ordered = ordered("Replacement printer", "PO/2026/123");
		move(this.officer.session(), ordered, "CANCELLED", null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("procurement.note-required"));
		move(this.officer.session(), ordered, "CANCELLED", "The supplier cannot deliver.").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CANCELLED"))
			.andExpect(jsonPath("$.order.reference").value("PO/2026/123"))
			.andExpect(jsonPath("$.approval.supplier").value("Lanka Computers"));
		String arrived = received("A second printer", "PO/2026/124");
		move(this.officer.session(), arrived, "CANCELLED", "Too late").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("procurement.invalid-status-transition"));
	}

	@Test
	void theCaseARequestCameFromIsToldWhenItIsOrderedReceivedAndGivenUp() throws Exception {
		String caseId = reportedCase("Printer keeps jamming");
		String timeline = base(this.a) + "/cases/" + caseId + "/timeline";
		String url = approved("Replacement printer", "\"caseId\": \"" + caseId + "\"");

		order(this.officer.session(), url, "PO/2026/125", TODAY.minusDays(3), TODAY.plusDays(2))
			.andExpect(status().isOk());
		asOfficer(get(timeline)).andExpect(jsonPath("$.content[-1].type").value("PROCUREMENT_ORDERED"))
			.andExpect(jsonPath("$.content[-1].note", endsWith("Replacement printer. Ordered from Lanka Computers"
					+ " (order PO/2026/125), expected by " + TODAY.plusDays(2))));
		receive(this.officer.session(), url, TODAY.minusDays(1), "GRN-0458").andExpect(status().isOk());
		asOfficer(get(timeline)).andExpect(jsonPath("$.content[-1].type").value("PROCUREMENT_RECEIVED"))
			.andExpect(jsonPath("$.content[-1].note",
					endsWith("Replacement printer. Arrived on " + TODAY.minusDays(1) + " with GRN-0458")));
		// Closing is housekeeping, and the case is not moved by any of this.
		move(this.officer.session(), url, "CLOSED", "Installed.").andExpect(status().isOk());
		asOfficer(get(timeline)).andExpect(jsonPath("$.content[-1].type").value("PROCUREMENT_RECEIVED"))
			.andExpect(jsonPath("$.content[*].type",
					contains("REPORTED", "PROCUREMENT_SUBMITTED", "PROCUREMENT_APPROVED", "PROCUREMENT_ORDERED",
							"PROCUREMENT_RECEIVED")));
		asOfficer(get(base(this.a) + "/cases/" + caseId)).andExpect(jsonPath("$.status").value("REPORTED"));

		String givenUp = approved("A second printer", "\"caseId\": \"" + caseId + "\"");
		move(this.officer.session(), givenUp, "CANCELLED", "No longer needed.").andExpect(status().isOk());
		asOfficer(get(timeline)).andExpect(jsonPath("$.content[-1].type").value("PROCUREMENT_CANCELLED"))
			.andExpect(jsonPath("$.content[-1].note", containsString("A second printer. Cancelled: No longer needed.")));
	}

	// --- isolation --------------------------------------------------------------------------

	@Test
	void anotherInstitutionOrdersReceivesAndEntersNothingHere() throws Exception {
		String url = approved("Replacement printer");
		String elsewhere = url.replace(this.a.id().toString(), this.b.id().toString());
		MockHttpSession outsider = this.b.administrator().session();
		String theirStore = location(this.b);

		order(outsider, elsewhere, "PO/1", TODAY, null).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("procurement.not-found"));
		order(outsider, url, "PO/1", TODAY, null).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		receive(outsider, elsewhere, TODAY, null).andExpect(status().isNotFound());
		move(outsider, elsewhere, "CANCELLED", "Not yours").andExpect(status().isNotFound());
		enter(outsider, elsewhere, """
				{"lineNumber": 1, "category": "PRINTER", "locationId": "%s"}
				""".formatted(theirStore)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("procurement.not-found"));

		asOfficer(get(url)).andExpect(jsonPath("$.status").value("APPROVED"))
			.andExpect(jsonPath("$.order").doesNotExist());
		as(outsider, get(base(this.b) + "/assets")).andExpect(jsonPath("$.page.totalElements").value(0));
	}

	// --- the database -----------------------------------------------------------------------

	@Test
	void theDatabaseHoldsTheRulesOfOrdersReceiptsAndWhatCameOfThemItself() throws Exception {
		UUID approved = UUID.fromString(idOf(approved("Replacement printer")));
		UUID ordered = UUID.fromString(idOf(ordered("A second printer", "PO/2026/126")));
		String receivedUrl = received("A third printer", "PO/2026/127");
		UUID received = UUID.fromString(idOf(receivedUrl));
		String store = location(this.a);
		UUID asset = UUID.fromString(JsonPath.read(as(this.officer.session(), post(receivedUrl + "/assets").content("""
				{"lineNumber": 1, "category": "PRINTER", "locationId": "%s"}
				""".formatted(store))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
				"$.id"));
		UUID me = this.officer.membershipId();
		UUID itemOfReceived = itemOf(received);
		UUID itemOfOrdered = itemOf(ordered);
		UUID assetOfB = UUID.fromString(id(as(this.b.administrator().session(), post(base(this.b) + "/assets").content("""
				{"category": "MONITOR", "description": "Theirs", "locationId": "%s"}
				""".formatted(location(this.b))))));
		UUID another = UUID.fromString(id(asOfficer(post(base(this.a) + "/assets").content("""
				{"category": "MONITOR", "description": "Another", "locationId": "%s"}
				""".formatted(store)))));

		// An order says under which reference and when, and only an approved request has one.
		refusedIn(this.a, "UPDATE procurement_request SET status = 'ORDERED' WHERE id = ?",
				"ck_procurement_request_order", approved);
		refusedIn(this.a, "UPDATE procurement_request SET ordered_on = current_date WHERE id = ?",
				"ck_procurement_request_order", approved);
		refusedIn(this.a, "UPDATE procurement_request SET order_reference = ' ' WHERE id = ?",
				"ck_procurement_request_order", ordered);
		refusedIn(this.a, "UPDATE procurement_request SET expected_on = ordered_on - 1 WHERE id = ?",
				"ck_procurement_request_order", ordered);
		// Exactly what was received says when, and nothing arrives before it is ordered.
		refusedIn(this.a, "UPDATE procurement_request SET status = 'RECEIVED' WHERE id = ?",
				"ck_procurement_request_receipt", ordered);
		refusedIn(this.a, "UPDATE procurement_request SET received_on = current_date WHERE id = ?",
				"ck_procurement_request_receipt", ordered);
		refusedIn(this.a, "UPDATE procurement_request SET received_on = ordered_on - 1 WHERE id = ?",
				"ck_procurement_request_receipt", received);
		// Exactly the closed requests say what there was to say at the end.
		refusedIn(this.a, "UPDATE procurement_request SET status = 'CLOSED' WHERE id = ?",
				"ck_procurement_request_closing", received);
		refusedIn(this.a, "UPDATE procurement_request SET closing_note = 'Done' WHERE id = ?",
				"ck_procurement_request_closing", received);

		// An asset is bought once, under a line of the request it is said to come from.
		refusedIn(this.a,
				"INSERT INTO procurement_asset (institution_id, request_id, item_id, asset_id, registered_by) VALUES (?, ?, ?, ?, ?)",
				"uq_procurement_asset_asset", this.a.id(), received, itemOfReceived, asset, me);
		refusedIn(this.a,
				"INSERT INTO procurement_asset (institution_id, request_id, item_id, asset_id, registered_by) VALUES (?, ?, ?, ?, ?)",
				"fk_procurement_asset_item", this.a.id(), received, itemOfOrdered, another, me);
		refusedIn(this.a,
				"INSERT INTO procurement_asset (institution_id, request_id, item_id, asset_id, registered_by) VALUES (?, ?, ?, ?, ?)",
				"fk_procurement_asset_asset", this.a.id(), received, itemOfReceived, assetOfB, me);
		// Another institution cannot write into this one's records, and what is written stays.
		refusedIn(this.b,
				"INSERT INTO procurement_asset (institution_id, request_id, item_id, asset_id, registered_by) VALUES (?, ?, ?, ?, ?)",
				"row-level security", this.a.id(), received, itemOfReceived, another, me);
		refusedIn(this.a, "UPDATE procurement_asset SET asset_id = ? WHERE request_id = ?", "permission denied",
				another, received);
		refusedIn(this.a, "DELETE FROM procurement_asset WHERE request_id = ?", "permission denied", received);
		Integer seenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM procurement_asset", Integer.class));
		assertThat(seenByB).isZero();
		asOfficer(get(receivedUrl)).andExpect(jsonPath("$.registeredAssets[*].id", hasItem(asset.toString())));
	}

	private UUID itemOf(UUID request) {
		return TestData.inInstitution(this.transactionTemplate, this.a.id(), () -> this.jdbcTemplate
			.queryForObject("SELECT id FROM procurement_item WHERE request_id = ?", UUID.class, request));
	}

}
