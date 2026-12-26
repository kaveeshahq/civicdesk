package com.civicdesk.asset;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.civicdesk.PostgresTestDatabase;
import com.civicdesk.TestData;
import com.civicdesk.TestInstitutions;
import com.civicdesk.TestInstitutions.Institution;
import com.civicdesk.TestInstitutions.JoinedMember;
import com.civicdesk.TestSessions;
import com.jayway.jsonpath.JsonPath;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import static com.civicdesk.TestCsrf.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Entering assets in the register, finding them and correcting them, end to end: the
 * application and its real database. Covers what an entry must say, who may do what, and that
 * one institution's register stays out of every other institution's reach.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PostgresTestDatabase.class)
class AssetApiIT {

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Colombo"));

	/** The desktop computer from Polonnaruwa, as it stands in the inventory book. */
	private static final String DESKTOP = """
			{"category": "DESKTOP", "description": "  Dell OptiPlex 3080 ", "inventoryNumber": "BOR/INV/2021/0456",
			 "serialNumber": "7XK2M93", "status": "IN_USE", "condition": "FAIR", "locationId": "%s",
			 "purchasedOn": "2021-03-15", "supplier": "Metropolitan Computers (Pvt) Ltd", "purchaseCost": 185000,
			 "purchaseReference": "PO/2021/118", "warrantyUntil": "2024-03-14", "notes": "8 GB RAM, 256 GB SSD"}
			""";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private Institution a;

	private Institution b;

	private JoinedMember officer;

	private String headOffice;

	private String polonnaruwa;

	@BeforeEach
	void twoInstitutionsAnItOfficerAndTwoLocations() throws Exception {
		this.a = TestInstitutions.createActive(this.mockMvc);
		this.b = TestInstitutions.createActive(this.mockMvc);
		this.officer = TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER");
		this.headOffice = location(this.a, "HO", "Head Office");
		this.polonnaruwa = location(this.a, "POL", "Polonnaruwa Rehabilitation Centre");
	}

	private static String base(Institution institution) {
		return "/api/v1/institutions/" + institution.id();
	}

	private static String assets(Institution institution) {
		return base(institution) + "/assets";
	}

	private ResultActions as(MockHttpSession session, MockHttpServletRequestBuilder request) throws Exception {
		return this.mockMvc.perform(request.session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

	private ResultActions asOfficer(MockHttpServletRequestBuilder request) throws Exception {
		return as(this.officer.session(), request);
	}

	private static String id(ResultActions created) throws Exception {
		return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
				"$.id");
	}

	private String location(Institution institution, String code, String name) throws Exception {
		return id(as(institution.administrator().session(), post(base(institution) + "/locations")
			.content("{\"code\": \"%s\", \"name\": \"%s\", \"type\": \"CENTRE\"}".formatted(code, name))));
	}

	/** An asset kept at the given location, with anything extra written as JSON members. */
	private static String asset(String category, String description, String locationId, String extra) {
		return "{\"category\": \"%s\", \"description\": \"%s\", \"locationId\": \"%s\"%s}".formatted(category,
				description, locationId, (extra != null) ? ", " + extra : "");
	}

	/** An asset at Head Office that says no more than it must. */
	private String plain(String description) {
		return asset("OTHER", description, this.headOffice, null);
	}

	private String numbered(String description, String inventoryNumber) {
		return asset("OTHER", description, this.headOffice, "\"inventoryNumber\": \"" + inventoryNumber + "\"");
	}

	private ResultActions register(String body) throws Exception {
		return asOfficer(post(assets(this.a)).content(body));
	}

	private ResultActions withdraw(String assetId, String reason) throws Exception {
		return asOfficer(
				post(assets(this.a) + "/" + assetId + "/withdraw").content("{\"reason\": \"%s\"}".formatted(reason)));
	}

	// --- entering an asset -------------------------------------------------------------------

	@Test
	void anAssetIsEnteredInTheRegisterAndReadBack() throws Exception {
		String id = id(register(DESKTOP.formatted(this.polonnaruwa)));
		String url = assets(this.a) + "/" + id;

		asOfficer(get(url)).andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(id))
			.andExpect(jsonPath("$.assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.status").value("IN_USE"))
			.andExpect(jsonPath("$.category").value("DESKTOP"))
			.andExpect(jsonPath("$.description").value("Dell OptiPlex 3080"))
			.andExpect(jsonPath("$.inventoryNumber").value("BOR/INV/2021/0456"))
			.andExpect(jsonPath("$.serialNumber").value("7XK2M93"))
			.andExpect(jsonPath("$.condition").value("FAIR"))
			.andExpect(jsonPath("$.location.id").value(this.polonnaruwa))
			.andExpect(jsonPath("$.location.code").value("POL"))
			.andExpect(jsonPath("$.location.name").value("Polonnaruwa Rehabilitation Centre"))
			.andExpect(jsonPath("$.purchasedOn").value("2021-03-15"))
			.andExpect(jsonPath("$.supplier").value("Metropolitan Computers (Pvt) Ltd"))
			.andExpect(jsonPath("$.purchaseCost").value(185000.00))
			.andExpect(jsonPath("$.purchaseReference").value("PO/2021/118"))
			.andExpect(jsonPath("$.warrantyUntil").value("2024-03-14"))
			.andExpect(jsonPath("$.warrantyState").value("EXPIRED"))
			.andExpect(jsonPath("$.notes").value("8 GB RAM, 256 GB SSD"))
			.andExpect(jsonPath("$.registeredBy.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.registeredBy.displayName").value("Invited Person"))
			.andExpect(jsonPath("$.withdrawnReason").doesNotExist())
			.andExpect(jsonPath("$.version").value(0))
			.andExpect(jsonPath("$.createdAt").isNotEmpty());
		asOfficer(get(url + "/history")).andExpect(jsonPath("$.content[*].type", contains("REGISTERED")))
			.andExpect(jsonPath("$.content[0].actor.membershipId").value(this.officer.membershipId().toString()))
			.andExpect(jsonPath("$.content[0].note").doesNotExist());
	}

	@Test
	void theAnswerToEnteringAnAssetSaysWhereToFindIt() throws Exception {
		String response = register(plain("Label printer")).andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getHeader("Location");

		asOfficer(get(response)).andExpect(status().isOk())
			.andExpect(jsonPath("$.description").value("Label printer"))
			// What was not said: kept in store, in good condition, nothing known about its purchase.
			.andExpect(jsonPath("$.status").value("IN_STORE"))
			.andExpect(jsonPath("$.condition").value("GOOD"))
			.andExpect(jsonPath("$.inventoryNumber").doesNotExist())
			.andExpect(jsonPath("$.serialNumber").doesNotExist())
			.andExpect(jsonPath("$.purchasedOn").doesNotExist())
			.andExpect(jsonPath("$.purchaseCost").doesNotExist())
			.andExpect(jsonPath("$.warrantyUntil").doesNotExist())
			.andExpect(jsonPath("$.warrantyState").value("NOT_RECORDED"));
	}

	@Test
	void anAssetMustSayWhatItIsAndWhereItIsKept() throws Exception {
		String closed = location(this.a, "OLD", "A store that has closed");
		as(this.a.administrator().session(), post(base(this.a) + "/locations/" + closed + "/deactivate"))
			.andExpect(status().isOk());

		for (String incomplete : new String[] {
				"{\"description\": \"No category\", \"locationId\": \"%s\"}".formatted(this.headOffice),
				asset("OTHER", "   ", this.headOffice, null), "{\"category\": \"OTHER\", \"description\": \"Nowhere\"}",
				asset("OTHER", "x".repeat(301), this.headOffice, null),
				asset("OTHER", "Costs less than nothing", this.headOffice, "\"purchaseCost\": -1"),
				asset("OTHER", "Costs a fraction of a cent", this.headOffice, "\"purchaseCost\": 100.505"),
				numbered("Number too long", "x".repeat(101)) }) {
			register(incomplete).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("validation.failed"));
		}
		// Kinds of equipment, uses and conditions nobody knows.
		register(asset("TOASTER", "A toaster", this.headOffice, null)).andExpect(status().isBadRequest());
		register(asset("OTHER", "Lost", this.headOffice, "\"status\": \"LOST\"")).andExpect(status().isBadRequest());
		register(asset("OTHER", "Shiny", this.headOffice, "\"condition\": \"SHINY\"")).andExpect(status().isBadRequest());
		register(asset("OTHER", "A mistake from the start", this.headOffice, "\"status\": \"WITHDRAWN\""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("asset.status-invalid"));
		// Dates that cannot be.
		register(asset("OTHER", "Not bought yet", this.headOffice, "\"purchasedOn\": \"" + TODAY.plusDays(1) + "\""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("asset.date-in-future"));
		register(asset("OTHER", "Warranty over before it began", this.headOffice,
				"\"purchasedOn\": \"2024-05-02\", \"warrantyUntil\": \"2024-05-01\""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("asset.warranty-before-purchase"));
		// Places it cannot be kept.
		register(asset("OTHER", "Kept nowhere known", UUID.randomUUID().toString(), null))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("location.not-found"));
		register(asset("OTHER", "Kept in a closed store", closed, null)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("location.inactive"));

		// Nothing was recorded, and no asset number was used up by the attempts.
		asOfficer(get(assets(this.a))).andExpect(jsonPath("$.content", hasSize(0)));
		register(asset("OTHER", "The first real asset", this.headOffice,
				"\"purchasedOn\": \"" + TODAY + "\", \"warrantyUntil\": \"" + TODAY + "\", \"purchaseCost\": 0"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.purchaseCost").value(0.00))
			// The warranty still holds on its last day.
			.andExpect(jsonPath("$.warrantyState").value("UNDER_WARRANTY"));
	}

	// --- asset numbers -----------------------------------------------------------------------

	@Test
	void assetNumbersRunInOrderSeparatelyForEachInstitution() throws Exception {
		MockHttpSession adminOfB = this.b.administrator().session();
		String officeOfB = location(this.b, "HO", "B's office");

		register(plain("One")).andExpect(jsonPath("$.assetNumber").value("AST-0001"));
		register(plain("Two")).andExpect(jsonPath("$.assetNumber").value("AST-0002"));
		as(adminOfB, post(assets(this.b)).content(asset("OTHER", "B's first", officeOfB, null)))
			.andExpect(jsonPath("$.assetNumber").value("AST-0001"));
		// A withdrawn entry keeps its number; it is never handed out again.
		String third = id(register(plain("Three")).andExpect(jsonPath("$.assetNumber").value("AST-0003")));
		withdraw(third, "Entered by mistake").andExpect(status().isOk());
		register(plain("Four")).andExpect(jsonPath("$.assetNumber").value("AST-0004"));
	}

	/** Several officers enter assets at the same instant: each gets its own number, with none skipped. */
	@Test
	void assetsEnteredAtTheSameMomentNeverShareANumber() throws Exception {
		int requests = 10;
		List<JoinedMember> officers = List.of(this.officer, TestInstitutions.join(this.mockMvc, this.a, "IT_OFFICER"),
				TestInstitutions.join(this.mockMvc, this.a, "ASSET_MANAGER"));
		CountDownLatch start = new CountDownLatch(1);
		List<Future<String>> pending = new ArrayList<>();

		try (ExecutorService executor = Executors.newFixedThreadPool(requests)) {
			for (int i = 0; i < requests; i++) {
				MockHttpSession session = officers.get(i % officers.size()).session();
				String body = plain("Simultaneous " + i);
				pending.add(executor.submit(() -> {
					start.await();
					String response = as(session, post(assets(this.a)).content(body)).andExpect(status().isCreated())
						.andReturn()
						.getResponse()
						.getContentAsString();
					return JsonPath.<String>read(response, "$.assetNumber");
				}));
			}
			start.countDown();

			List<String> numbers = new ArrayList<>();
			for (Future<String> result : pending) {
				numbers.add(result.get());
			}
			List<String> expected = new ArrayList<>();
			for (int n = 1; n <= requests; n++) {
				expected.add("AST-%04d".formatted(n));
			}
			assertThat(numbers).containsExactlyInAnyOrderElementsOf(expected);
		}
	}

	// --- inventory numbers -------------------------------------------------------------------

	@Test
	void anInventoryNumberNamesOnePieceOfEquipmentHoweverItIsTyped() throws Exception {
		String officeOfB = location(this.b, "HO", "B's office");
		String first = id(register(numbered("The computer", "BOR/INV/2021/0456")));

		register(numbered("Its double", "BOR/INV/2021/0456")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.inventory-number-taken"))
			.andExpect(jsonPath("$.detail").value("The inventory number BOR/INV/2021/0456 is already carried by"
					+ " AST-0001. An inventory number names one piece of equipment."));
		register(numbered("Its double in small letters", "bor/inv/2021/0456")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.inventory-number-taken"));
		register(numbered("Its double with spaces", "  BOR/INV/2021/0456  ")).andExpect(status().isConflict());
		// Any number of assets may have no inventory number yet, and serial numbers may repeat.
		String second = id(register(asset("OTHER", "Not in the book yet", this.headOffice, "\"serialNumber\": \"SN-1\""))
			.andExpect(jsonPath("$.assetNumber").value("AST-0002")));
		register(asset("OTHER", "Not in the book either", this.headOffice, "\"serialNumber\": \"SN-1\""))
			.andExpect(status().isCreated());
		// Another institution keeps its own book.
		as(this.b.administrator().session(),
				post(assets(this.b)).content(asset("OTHER", "B's computer", officeOfB,
						"\"inventoryNumber\": \"BOR/INV/2021/0456\"")))
			.andExpect(status().isCreated());

		// A correction cannot take a number that is carried, but an asset may keep its own.
		String change = "{\"category\": \"OTHER\", \"description\": \"%s\", \"inventoryNumber\": \"%s\", \"version\": %d}";
		asOfficer(put(assets(this.a) + "/" + second)
			.content(change.formatted("Not in the book yet", "Bor/Inv/2021/0456", 0))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.inventory-number-taken"));
		asOfficer(put(assets(this.a) + "/" + first).content(change.formatted("The computer", "bor/inv/2021/0456", 0)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.inventoryNumber").value("bor/inv/2021/0456"));

		// An entry made by mistake gives its number up, so the right entry can carry it.
		withdraw(first, "The wrong computer was entered").andExpect(status().isOk())
			.andExpect(jsonPath("$.inventoryNumber").value("bor/inv/2021/0456"));
		asOfficer(put(assets(this.a) + "/" + second)
			.content(change.formatted("Not in the book yet", "BOR/INV/2021/0456", 0))).andExpect(status().isOk())
			.andExpect(jsonPath("$.inventoryNumber").value("BOR/INV/2021/0456"));
		asOfficer(get(assets(this.a)).param("q", "bor/inv/2021/0456")).andExpect(jsonPath("$.content", hasSize(2)));
	}

	/** The same inventory number entered by several people at the same instant is given to one of them. */
	@Test
	void theSameInventoryNumberEnteredAtTheSameMomentIsCarriedByOneAssetOnly() throws Exception {
		int requests = 6;
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Integer>> pending = new ArrayList<>();
		List<Integer> answers = new ArrayList<>();

		try (ExecutorService executor = Executors.newFixedThreadPool(requests)) {
			for (int i = 0; i < requests; i++) {
				String body = numbered("Simultaneous " + i, "BOR/INV/2026/0001");
				pending.add(executor.submit(() -> {
					start.await();
					return register(body).andReturn().getResponse().getStatus();
				}));
			}
			start.countDown();
			for (Future<Integer> result : pending) {
				answers.add(result.get());
			}
		}

		// One was let in. The others were told the number is taken, not that something broke.
		assertThat(answers).containsOnlyOnce(201);
		assertThat(answers).filteredOn((answer) -> answer != 201).hasSize(requests - 1).containsOnly(409);
		asOfficer(get(assets(this.a)).param("q", "BOR/INV/2026/0001"))
			.andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].assetNumber").value("AST-0001"));
		// The ones turned away used up no asset number.
		register(plain("The next asset")).andExpect(jsonPath("$.assetNumber").value("AST-0002"));
	}

	// --- who may use the register ------------------------------------------------------------

	@Test
	void onlyThoseWhoKeepTheRegisterSeeAndChangeIt() throws Exception {
		JoinedMember staff = TestInstitutions.join(this.mockMvc, this.a, "STAFF");
		JoinedMember manager = TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER");
		String id = id(register(plain("A computer")));
		String url = assets(this.a) + "/" + id;
		String correction = "{\"category\": \"OTHER\", \"description\": \"Changed\", \"version\": 0}";

		for (MockHttpSession outsider : new MockHttpSession[] { staff.session(), manager.session() }) {
			as(outsider, get(assets(this.a))).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("auth.forbidden"));
			as(outsider, get(url)).andExpect(status().isForbidden());
			as(outsider, get(url + "/history")).andExpect(status().isForbidden());
			as(outsider, post(assets(this.a)).content(plain("Planted"))).andExpect(status().isForbidden());
			as(outsider, put(url).content(correction)).andExpect(status().isForbidden());
			as(outsider, post(url + "/withdraw").content("{\"reason\": \"Mine\"}")).andExpect(status().isForbidden());
		}
		this.mockMvc.perform(get(assets(this.a))).andExpect(status().isUnauthorized());
		// The platform administrator has no way into an institution's register either.
		as(TestSessions.signInAsAdmin(this.mockMvc), get(assets(this.a))).andExpect(status().isForbidden());

		// The institution's administrator keeps the register too.
		as(this.a.administrator().session(), post(assets(this.a)).content(plain("From the administrator")))
			.andExpect(status().isCreated());
		as(this.a.administrator().session(), get(assets(this.a))).andExpect(jsonPath("$.content", hasSize(2)));
		asOfficer(get(url)).andExpect(jsonPath("$.description").value("A computer"))
			.andExpect(jsonPath("$.version").value(0));
	}

	/**
	 * A store keeper keeps the register, and looks after what is asked to be bought, without
	 * being given the rest of what IT staff may do.
	 */
	@Test
	void anAssetManagerKeepsTheRegisterAndNothingElseOfIt() throws Exception {
		JoinedMember storeKeeper = TestInstitutions.join(this.mockMvc, this.a, "ASSET_MANAGER");
		MockHttpSession session = storeKeeper.session();

		this.mockMvc.perform(get(base(this.a) + "/membership").session(session))
			.andExpect(jsonPath("$.roles", contains("ASSET_MANAGER")))
			.andExpect(jsonPath("$.permissions", containsInAnyOrder("institution.asset.view", "institution.asset.manage",
					"institution.asset.view-own", "institution.member.view", "institution.structure.view",
					"institution.case.report", "institution.incident.view-current",
					"institution.procurement.request", "institution.procurement.manage",
					"institution.report.view")));

		String id = id(as(session, post(assets(this.a)).content(plain("A monitor from the store"))));
		String url = assets(this.a) + "/" + id;
		as(session, get(assets(this.a))).andExpect(jsonPath("$.content", hasSize(1)));
		as(session, put(url).content("{\"category\": \"MONITOR\", \"description\": \"Monitor, 24 inch\", \"version\": 0}"))
			.andExpect(status().isOk());
		as(session, get(url + "/history")).andExpect(jsonPath("$.content[*].type", contains("REGISTERED", "DETAILS_CHANGED")))
			.andExpect(jsonPath("$.content[1].actor.membershipId").value(storeKeeper.membershipId().toString()));
		as(session, post(url + "/withdraw").content("{\"reason\": \"Counted twice\"}")).andExpect(status().isOk());

		// Not the transfers, the letters, everybody's cases or the institution's set-up.
		as(session, get(base(this.a) + "/transfers")).andExpect(status().isForbidden());
		as(session, get(base(this.a) + "/letters")).andExpect(status().isForbidden());
		as(session, post(base(this.a) + "/locations").content("{\"code\": \"NEW\", \"name\": \"New\", \"type\": \"CENTRE\"}"))
			.andExpect(status().isForbidden());
		as(session, get(base(this.a) + "/locations")).andExpect(status().isOk());
		// The roles that had no part in the register before still have none, and IT staff now do.
		this.mockMvc.perform(get(base(this.a) + "/membership").session(this.officer.session()))
			.andExpect(jsonPath("$.permissions", hasItems("institution.asset.view", "institution.asset.manage")));
		this.mockMvc
			.perform(get(base(this.a) + "/membership")
				.session(TestInstitutions.join(this.mockMvc, this.a, "DEPARTMENT_MANAGER", "STAFF").session()))
			.andExpect(jsonPath("$.permissions", not(hasItems("institution.asset.view"))))
			.andExpect(jsonPath("$.permissions", not(hasItems("institution.asset.manage"))));
	}

	// --- finding assets ----------------------------------------------------------------------

	@Test
	void theRegisterCanBeSearchedFilteredAndSorted() throws Exception {
		register(DESKTOP.formatted(this.polonnaruwa)).andExpect(status().isCreated());
		register(asset("PRINTER", "HP LaserJet Pro M404dn", this.headOffice,
				"\"serialNumber\": \"SN-88-PRN-100%\", \"status\": \"UNDER_REPAIR\", \"condition\": \"NOT_WORKING\","
						+ " \"supplier\": \"ABC Computers, Colombo 03\", \"purchaseReference\": \"GRN/2025/0077\","
						+ " \"purchasedOn\": \"2025-06-01\", \"warrantyUntil\": \"" + TODAY.plusMonths(6) + "\""))
			.andExpect(status().isCreated());
		register(asset("NETWORK_DEVICE", "Cisco Catalyst 2960 switch", this.headOffice, null))
			.andExpect(status().isCreated());

		// Most recently entered first.
		asOfficer(get(assets(this.a)))
			.andExpect(jsonPath("$.content[*].description",
					contains("Cisco Catalyst 2960 switch", "HP LaserJet Pro M404dn", "Dell OptiPlex 3080")))
			.andExpect(jsonPath("$.page.totalElements").value(3));
		asOfficer(get(assets(this.a)).param("status", "UNDER_REPAIR"))
			.andExpect(jsonPath("$.content[*].description", contains("HP LaserJet Pro M404dn")));
		asOfficer(get(assets(this.a)).param("status", "IN_STORE"))
			.andExpect(jsonPath("$.content[*].description", contains("Cisco Catalyst 2960 switch")));
		asOfficer(get(assets(this.a)).param("category", "DESKTOP"))
			.andExpect(jsonPath("$.content[*].description", contains("Dell OptiPlex 3080")));
		asOfficer(get(assets(this.a)).param("condition", "NOT_WORKING"))
			.andExpect(jsonPath("$.content[*].description", contains("HP LaserJet Pro M404dn")));
		asOfficer(get(assets(this.a)).param("locationId", this.headOffice)).andExpect(jsonPath("$.content", hasSize(2)));
		asOfficer(get(assets(this.a)).param("locationId", this.polonnaruwa))
			.andExpect(jsonPath("$.content[*].description", contains("Dell OptiPlex 3080")));
		asOfficer(get(assets(this.a)).param("locationId", UUID.randomUUID().toString()))
			.andExpect(jsonPath("$.content", hasSize(0)));
		// Warranties: still running, run out, and never written down.
		asOfficer(get(assets(this.a)).param("warranty", "UNDER_WARRANTY"))
			.andExpect(jsonPath("$.content[*].description", contains("HP LaserJet Pro M404dn")))
			.andExpect(jsonPath("$.content[0].warrantyState").value("UNDER_WARRANTY"));
		asOfficer(get(assets(this.a)).param("warranty", "EXPIRED"))
			.andExpect(jsonPath("$.content[*].description", contains("Dell OptiPlex 3080")));
		asOfficer(get(assets(this.a)).param("warranty", "NOT_RECORDED"))
			.andExpect(jsonPath("$.content[*].description", contains("Cisco Catalyst 2960 switch")));

		// Text is looked for in the numbers, the description, the supplier and the purchase reference.
		asOfficer(get(assets(this.a)).param("q", "OPTIPLEX")).andExpect(jsonPath("$.content", hasSize(1)));
		asOfficer(get(assets(this.a)).param("q", "ast-0003"))
			.andExpect(jsonPath("$.content[*].description", contains("Cisco Catalyst 2960 switch")));
		asOfficer(get(assets(this.a)).param("q", "inv/2021"))
			.andExpect(jsonPath("$.content[*].description", contains("Dell OptiPlex 3080")));
		asOfficer(get(assets(this.a)).param("q", "sn-88"))
			.andExpect(jsonPath("$.content[*].description", contains("HP LaserJet Pro M404dn")));
		asOfficer(get(assets(this.a)).param("q", "abc computers")).andExpect(jsonPath("$.content", hasSize(1)));
		asOfficer(get(assets(this.a)).param("q", "grn/2025")).andExpect(jsonPath("$.content", hasSize(1)));
		asOfficer(get(assets(this.a)).param("q", "100%")).andExpect(jsonPath("$.content", hasSize(1)));
		asOfficer(get(assets(this.a)).param("q", "1_0%")).andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(assets(this.a)).param("q", "8 GB RAM")).andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(assets(this.a)).param("q", "laserjet").param("locationId", this.polonnaruwa))
			.andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(assets(this.a)).param("category", "PRINTER").param("status", "UNDER_REPAIR"))
			.andExpect(jsonPath("$.content", hasSize(1)));

		asOfficer(get(assets(this.a)).param("sort", "assetNumber,asc"))
			.andExpect(jsonPath("$.content[0].description").value("Dell OptiPlex 3080"));
		asOfficer(get(assets(this.a)).param("sort", "description,asc"))
			.andExpect(jsonPath("$.content[*].assetNumber", contains("AST-0003", "AST-0001", "AST-0002")));
		asOfficer(get(assets(this.a)).param("size", "2").param("page", "1"))
			.andExpect(jsonPath("$.content[*].description", contains("Dell OptiPlex 3080")));
		asOfficer(get(assets(this.a)).param("sort", "notes")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
		asOfficer(get(assets(this.a)).param("status", "LOST")).andExpect(status().isBadRequest());
		asOfficer(get(assets(this.a)).param("warranty", "FOREVER")).andExpect(status().isBadRequest());
		asOfficer(get(assets(this.a) + "/" + UUID.randomUUID())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
	}

	// --- correcting an entry -----------------------------------------------------------------

	@Test
	void correctingAnEntryRecordsWhatChangedAndWhoChangedIt() throws Exception {
		String id = id(register(DESKTOP.formatted(this.polonnaruwa)));
		String url = assets(this.a) + "/" + id;
		String corrected = """
				{"category": "DESKTOP", "description": "Dell OptiPlex 3080 Micro", "inventoryNumber": "BOR/INV/2021/0465",
				 "serialNumber": "7XK2M93", "purchasedOn": "%s", "supplier": "Metropolitan Computers (Pvt) Ltd",
				 "purchaseCost": 187500.50, "purchaseReference": "PO/2021/118", "warrantyUntil": "%s",
				 "notes": "8 GB RAM, 256 GB SSD", "version": %d}
				""";

		as(this.a.administrator().session(), put(url).content(corrected.formatted("2021-03-15", "2024-03-14", 0)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.description").value("Dell OptiPlex 3080 Micro"))
			.andExpect(jsonPath("$.inventoryNumber").value("BOR/INV/2021/0465"))
			.andExpect(jsonPath("$.purchaseCost").value(187500.50))
			.andExpect(jsonPath("$.version").value(1))
			// What a correction of the details leaves as it was.
			.andExpect(jsonPath("$.assetNumber").value("AST-0001"))
			.andExpect(jsonPath("$.status").value("IN_USE"))
			.andExpect(jsonPath("$.condition").value("FAIR"))
			.andExpect(jsonPath("$.location.id").value(this.polonnaruwa))
			// Still shown as entered by the officer who first recorded it.
			.andExpect(jsonPath("$.registeredBy.membershipId").value(this.officer.membershipId().toString()));

		// Someone still looking at the old version is told, and nothing is overwritten.
		asOfficer(put(url).content(corrected.formatted("2021-03-16", "2024-03-14", 0))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.stale-version"));
		// Sending the same details again changes nothing and records nothing.
		asOfficer(put(url).content(corrected.formatted("2021-03-15", "2024-03-14", 1))).andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(1));
		// A correction that breaks the rules is refused and leaves the entry alone.
		asOfficer(put(url).content(corrected.formatted(TODAY.plusDays(1), TODAY.plusYears(3), 1)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("asset.date-in-future"));
		asOfficer(put(url).content(corrected.formatted("2021-03-15", "2021-03-14", 1)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("asset.warranty-before-purchase"));
		asOfficer(put(url).content("{\"category\": \"DESKTOP\", \"description\": \"No version\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"));
		asOfficer(put(assets(this.a) + "/" + UUID.randomUUID()).content(corrected.formatted("2021-03-15", "2024-03-14", 0)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		// A detail that is left out is cleared.
		asOfficer(put(url).content("{\"category\": \"DESKTOP\", \"description\": \"Dell OptiPlex 3080 Micro\","
				+ " \"inventoryNumber\": \"BOR/INV/2021/0465\", \"purchaseCost\": 187500.5, \"version\": 1}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.serialNumber").doesNotExist())
			.andExpect(jsonPath("$.warrantyUntil").doesNotExist())
			.andExpect(jsonPath("$.warrantyState").value("NOT_RECORDED"))
			.andExpect(jsonPath("$.version").value(2));

		asOfficer(get(url)).andExpect(jsonPath("$.version").value(2));
		asOfficer(get(url + "/history"))
			.andExpect(jsonPath("$.content[*].type", contains("REGISTERED", "DETAILS_CHANGED", "DETAILS_CHANGED")))
			.andExpect(jsonPath("$.content[1].note")
				.value("Description: Dell OptiPlex 3080 → Dell OptiPlex 3080 Micro;"
						+ " Inventory number: BOR/INV/2021/0456 → BOR/INV/2021/0465;"
						+ " Purchase cost: 185000.00 → 187500.50"))
			.andExpect(jsonPath("$.content[1].actor.membershipId")
				.value(not(this.officer.membershipId().toString())))
			.andExpect(jsonPath("$.content[2].note")
				.value("Serial number: 7XK2M93 → (none); Purchased on: 2021-03-15 → (none);"
						+ " Supplier: Metropolitan Computers (Pvt) Ltd → (none); Purchase reference: PO/2021/118 → (none);"
						+ " Warranty until: 2024-03-14 → (none); Notes changed"))
			.andExpect(jsonPath("$.page.totalElements").value(3));
		asOfficer(get(url + "/history").param("sort", "occurredAt,desc"))
			.andExpect(jsonPath("$.content[*].type", contains("DETAILS_CHANGED", "DETAILS_CHANGED", "REGISTERED")));
		asOfficer(get(url + "/history").param("sort", "note")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid-sort"));
	}

	// --- entered by mistake ------------------------------------------------------------------

	@Test
	void anEntryMadeByMistakeIsWithdrawnWithAReasonAndStaysOnRecord() throws Exception {
		String id = id(register(DESKTOP.formatted(this.polonnaruwa)));
		String url = assets(this.a) + "/" + id;

		withdraw(id, "   ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("validation.failed"));
		withdraw(id, "  Entered twice; the computer is AST-0002. ").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("WITHDRAWN"))
			.andExpect(jsonPath("$.withdrawnReason").value("Entered twice; the computer is AST-0002."))
			// It keeps what it said.
			.andExpect(jsonPath("$.description").value("Dell OptiPlex 3080"))
			.andExpect(jsonPath("$.inventoryNumber").value("BOR/INV/2021/0456"))
			.andExpect(jsonPath("$.version").value(1));

		withdraw(id, "Again").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("asset.withdrawn"));
		asOfficer(put(url).content("{\"category\": \"DESKTOP\", \"description\": \"Brought back\", \"version\": 1}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("asset.withdrawn"));
		withdraw(UUID.randomUUID().toString(), "Nothing there").andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));

		// Still there to be read, and found among the rest.
		asOfficer(get(url)).andExpect(jsonPath("$.status").value("WITHDRAWN"));
		asOfficer(get(assets(this.a))).andExpect(jsonPath("$.content", hasSize(1)));
		asOfficer(get(assets(this.a)).param("status", "WITHDRAWN")).andExpect(jsonPath("$.content", hasSize(1)));
		asOfficer(get(assets(this.a)).param("status", "IN_USE")).andExpect(jsonPath("$.content", hasSize(0)));
		asOfficer(get(url + "/history")).andExpect(jsonPath("$.content[*].type", contains("REGISTERED", "WITHDRAWN")))
			.andExpect(jsonPath("$.content[1].note").value("Entered twice; the computer is AST-0002."));
	}

	@Test
	void theListCanLeaveOutWhatTheInstitutionNoLongerHas() throws Exception {
		register(plain("Kept in the store")).andExpect(status().isCreated());
		String gone = id(register(plain("Condemned by the board of survey")));
		String mistake = id(register(plain("Entered twice")));
		String today = LocalDate.now(ZoneId.of("Asia/Colombo")).toString();
		asOfficer(post(assets(this.a) + "/" + gone + "/dispose").content("""
				{"disposedOn": "%s", "method": "CONDEMNED", "reason": "Beyond economical repair."}
				""".formatted(today))).andExpect(status().isOk());
		withdraw(mistake, "Entered twice.").andExpect(status().isOk());

		// Everything is listed unless asked otherwise.
		asOfficer(get(assets(this.a))).andExpect(jsonPath("$.page.totalElements").value(3));
		asOfficer(get(assets(this.a)).param("inRegister", "false"))
			.andExpect(jsonPath("$.page.totalElements").value(3));
		asOfficer(get(assets(this.a)).param("inRegister", "true"))
			.andExpect(jsonPath("$.page.totalElements").value(1))
			.andExpect(jsonPath("$.content[0].description").value("Kept in the store"));
		// It narrows like any other filter: with a status it contradicts, nothing is left.
		asOfficer(get(assets(this.a)).param("inRegister", "true").param("status", "IN_STORE"))
			.andExpect(jsonPath("$.page.totalElements").value(1));
		asOfficer(get(assets(this.a)).param("inRegister", "true").param("status", "DISPOSED"))
			.andExpect(jsonPath("$.page.totalElements").value(0));
		asOfficer(get(assets(this.a)).param("inRegister", "maybe")).andExpect(status().isBadRequest());
	}

	// --- institutions stay apart -------------------------------------------------------------

	@Test
	void anotherInstitutionsRegisterAndLocationsAreOutOfReach() throws Exception {
		String assetOfA = id(register(numbered("A's computer", "INV-1")));
		MockHttpSession adminOfB = this.b.administrator().session();
		String officeOfB = location(this.b, "HO", "B's office");
		String change = "{\"category\": \"OTHER\", \"description\": \"Taken over\", \"version\": 0}";

		as(adminOfB, get(assets(this.b))).andExpect(jsonPath("$.content", hasSize(0)));
		// Through their own institution's address: the asset is not theirs to find.
		as(adminOfB, get(assets(this.b) + "/" + assetOfA)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("asset.not-found"));
		as(adminOfB, get(assets(this.b) + "/" + assetOfA + "/history")).andExpect(status().isNotFound());
		as(adminOfB, put(assets(this.b) + "/" + assetOfA).content(change)).andExpect(status().isNotFound());
		as(adminOfB, post(assets(this.b) + "/" + assetOfA + "/withdraw").content("{\"reason\": \"Not yours\"}"))
			.andExpect(status().isNotFound());
		// Through A's address: B's administrator is nobody there.
		as(adminOfB, get(assets(this.a))).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
		as(adminOfB, get(assets(this.a) + "/" + assetOfA)).andExpect(status().isNotFound());
		as(adminOfB, post(assets(this.a)).content(plain("Planted"))).andExpect(status().isNotFound());
		// B cannot keep anything at one of A's locations, nor look into them.
		as(adminOfB, post(assets(this.b)).content(asset("OTHER", "B's printer", this.headOffice, null)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("location.not-found"));
		as(adminOfB, get(assets(this.b)).param("locationId", this.headOffice))
			.andExpect(jsonPath("$.content", hasSize(0)));
		as(adminOfB, get(assets(this.b)).param("q", "INV-1")).andExpect(jsonPath("$.content", hasSize(0)));
		// A's inventory numbers do not stand in B's way.
		as(adminOfB,
				post(assets(this.b)).content(asset("OTHER", "B's computer", officeOfB, "\"inventoryNumber\": \"INV-1\"")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.assetNumber").value("AST-0001"));

		asOfficer(get(assets(this.a))).andExpect(jsonPath("$.content[*].description", contains("A's computer")));
		asOfficer(get(assets(this.a) + "/" + assetOfA)).andExpect(jsonPath("$.version").value(0))
			.andExpect(jsonPath("$.status").value("IN_STORE"));
	}

	/** The database itself keeps registers, their histories and their numbering apart. */
	@Test
	void theDatabaseKeepsRegistersApartForPlainSql() throws Exception {
		JoinedMember officerOfB = TestInstitutions.join(this.mockMvc, this.b, "IT_OFFICER");
		String officeOfB = location(this.b, "HO", "B's office");
		String assetOfA = id(register(plain("A's computer")));
		as(officerOfB.session(), post(assets(this.b)).content(asset("OTHER", "B's printer", officeOfB, null)))
			.andExpect(status().isCreated());
		UUID admin = TestData.adminId(this.jdbcTemplate);

		List<String> seenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForList("SELECT description FROM asset", String.class));
		Long historySeenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM asset_activity", Long.class));
		Long countersSeenByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM asset_number", Long.class));
		Integer changedByB = TestData.inInstitution(this.transactionTemplate, this.b.id(),
				() -> this.jdbcTemplate.update("UPDATE asset SET description = 'Taken over'"));
		Long seenByNobody = this.transactionTemplate
			.execute((status) -> this.jdbcTemplate.queryForObject("SELECT count(*) FROM asset", Long.class));

		assertThat(seenByB).containsExactly("B's printer");
		assertThat(historySeenByB).isEqualTo(1);
		assertThat(countersSeenByB).isEqualTo(1);
		assertThat(changedByB).isEqualTo(1);
		assertThat(seenByNobody).isZero();
		asOfficer(get(assets(this.a) + "/" + assetOfA)).andExpect(jsonPath("$.description").value("A's computer"));
		// An asset of B's cannot be kept at one of A's locations, even with plain SQL.
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.b.id(),
					() -> this.jdbcTemplate.update("""
							INSERT INTO asset (institution_id, asset_number, status, category, description,
							                   physical_condition, location_id, registered_by, created_by, updated_by)
							VALUES (?, 'AST-9999', 'IN_STORE', 'OTHER', 'Planted', 'GOOD', ?, ?, ?, ?)
							""", this.b.id(), UUID.fromString(this.headOffice), officerOfB.membershipId(), admin, admin)))
			.rootCause()
			.hasMessageContaining("fk_asset_location");
	}

	/** An asset's history can be added to but never rewritten or erased, and no asset can be deleted. */
	@Test
	void assetsAndTheirHistoryCannotBeErased() throws Exception {
		id(register(plain("A computer with a history")));

		for (String attempt : new String[] { "UPDATE asset_activity SET note = 'rewritten'", "DELETE FROM asset_activity",
				"DELETE FROM asset", "DELETE FROM asset_number" }) {
			Assertions
				.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
						() -> this.jdbcTemplate.update(attempt)))
				.as(attempt)
				.rootCause()
				.hasMessageContaining("permission denied");
		}
	}

	/** The rules of the register hold even for SQL that skips the application. */
	@Test
	void theDatabaseHoldsTheRulesOfTheRegisterItself() throws Exception {
		UUID asset = UUID.fromString(id(register(DESKTOP.formatted(this.polonnaruwa))));
		UUID other = UUID.fromString(id(register(plain("Another computer"))));

		refused("UPDATE asset SET status = 'LOST' WHERE id = ?", "ck_asset_status", asset);
		refused("UPDATE asset SET category = 'TOASTER' WHERE id = ?", "ck_asset_category", asset);
		refused("UPDATE asset SET physical_condition = 'SHINY' WHERE id = ?", "ck_asset_condition", asset);
		refused("UPDATE asset SET description = '  ' WHERE id = ?", "ck_asset_description", asset);
		refused("UPDATE asset SET inventory_number = ' ' WHERE id = ?", "ck_asset_inventory_number", asset);
		refused("UPDATE asset SET serial_number = '' WHERE id = ?", "ck_asset_serial_number", asset);
		refused("UPDATE asset SET purchase_cost = -0.01 WHERE id = ?", "ck_asset_purchase_cost", asset);
		refused("UPDATE asset SET warranty_until = '2021-03-14' WHERE id = ?", "ck_asset_warranty", asset);
		// Exactly the entries made by mistake say why.
		refused("UPDATE asset SET status = 'WITHDRAWN' WHERE id = ?", "ck_asset_withdrawn_reason", asset);
		refused("UPDATE asset SET withdrawn_reason = 'Because' WHERE id = ?", "ck_asset_withdrawn_reason", asset);
		// One inventory number, one asset, however it is typed; and one asset number each.
		refused("UPDATE asset SET inventory_number = 'bor/inv/2021/0456' WHERE id = ?", "uq_asset_inventory_number",
				other);
		refused("UPDATE asset SET asset_number = 'AST-0001' WHERE id = ?", "uq_asset_number", other);
		// Kinds of entry nobody knows.
		refused("""
				INSERT INTO asset_activity (institution_id, asset_id, activity_type, actor)
				SELECT institution_id, id, 'TELEPORTED', registered_by FROM asset WHERE id = ?
				""", "ck_asset_activity_type", asset);
	}

	private void refused(String sql, String constraint, Object... arguments) {
		Assertions
			.assertThatThrownBy(() -> TestData.inInstitution(this.transactionTemplate, this.a.id(),
					() -> this.jdbcTemplate.update(sql, arguments)))
			.as(sql)
			.rootCause()
			.hasMessageContaining(constraint);
	}

}
