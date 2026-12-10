package com.civicdesk;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static com.civicdesk.TestCsrf.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sets up institutions and their people for integration tests by going through the real API,
 * the same way a Platform Administrator and an invited person would.
 */
public final class TestInstitutions {

	public static final String MEMBER_PASSWORD = "member-password-123";

	private static final String PLATFORM = "/api/v1/platform/institutions";

	private TestInstitutions() {
	}

	/** A person who has accepted an invitation, with a session signed in as them. */
	public record Member(String email, MockHttpSession session) {
	}

	/** An institution together with its first administrator. */
	public record Institution(UUID id, String code, String name, Member administrator) {
	}

	/** Creates an institution, gives it an administrator who accepts, and activates it. */
	public static Institution createActive(MockMvc mockMvc) throws Exception {
		MockHttpSession platformAdmin = TestSessions.signInAsAdmin(mockMvc);
		Institution pending = createPendingWithAdministrator(mockMvc, platformAdmin);
		asPlatformAdmin(mockMvc, platformAdmin, post(PLATFORM + "/" + pending.id() + "/activate"))
			.andExpect(status().isOk());
		return pending;
	}

	/** As {@link #createActive}, but the institution is left {@code PENDING}. */
	public static Institution createPendingWithAdministrator(MockMvc mockMvc, MockHttpSession platformAdmin)
			throws Exception {
		String code = TestData.uniqueInstitutionCode();
		String name = "Institution " + code;
		UUID id = create(mockMvc, platformAdmin, code, name);
		String email = uniqueEmail();
		String token = inviteAdministrator(mockMvc, platformAdmin, id, email);
		accept(mockMvc, token, MEMBER_PASSWORD).andExpect(status().isOk());
		return new Institution(id, code, name, new Member(email, TestSessions.signIn(mockMvc, email, MEMBER_PASSWORD)));
	}

	/** Creates a {@code PENDING} institution with nobody in it. */
	public static UUID create(MockMvc mockMvc, MockHttpSession platformAdmin, String code, String name)
			throws Exception {
		String response = asPlatformAdmin(mockMvc, platformAdmin, post(PLATFORM).content("""
				{"code": "%s", "name": "%s", "type": "OTHER"}
				""".formatted(code, name))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return UUID.fromString(JsonPath.read(response, "$.id"));
	}

	/** Invites an administrator and returns the invitation token. */
	public static String inviteAdministrator(MockMvc mockMvc, MockHttpSession platformAdmin, UUID institutionId,
			String email) throws Exception {
		String response = inviteAdministratorRequest(mockMvc, platformAdmin, institutionId, email)
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(response, "$.token");
	}

	public static ResultActions inviteAdministratorRequest(MockMvc mockMvc, MockHttpSession platformAdmin,
			UUID institutionId, String email) throws Exception {
		return asPlatformAdmin(mockMvc, platformAdmin,
				post(PLATFORM + "/" + institutionId + "/administrators").content("""
						{"email": "%s", "displayName": "Invited Person"}
						""".formatted(email)));
	}

	/** Accepts an invitation as someone who is not signed in. */
	public static ResultActions accept(MockMvc mockMvc, String token, String password) throws Exception {
		String body = (password != null) ? "{\"token\": \"%s\", \"password\": \"%s\"}".formatted(token, password)
				: "{\"token\": \"%s\"}".formatted(token);
		return mockMvc
			.perform(post("/api/v1/invitations/accept").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	/** Someone who joined an institution through an invitation from its administrator. */
	public record JoinedMember(UUID membershipId, String email, MockHttpSession session) {
	}

	/**
	 * Has the institution's administrator invite a new person with the given roles, has that
	 * person accept, and signs them in.
	 */
	public static JoinedMember join(MockMvc mockMvc, Institution institution, String... roles) throws Exception {
		String email = uniqueEmail();
		String response = inviteMemberRequest(mockMvc, institution, email, null, null, roles)
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		accept(mockMvc, JsonPath.read(response, "$.token"), MEMBER_PASSWORD).andExpect(status().isOk());
		return new JoinedMember(UUID.fromString(JsonPath.read(response, "$.membershipId")), email,
				TestSessions.signIn(mockMvc, email, MEMBER_PASSWORD));
	}

	/** An invitation issued by the institution's own administrator. */
	public static ResultActions inviteMemberRequest(MockMvc mockMvc, Institution institution, String email,
			String departmentId, String locationId, String... roles) throws Exception {
		String body = """
				{"email": "%s", "displayName": "Invited Person", "roles": [%s], "departmentId": %s, "locationId": %s}
				""".formatted(email, "\"" + String.join("\", \"", roles) + "\"", quoted(departmentId),
				quoted(locationId));
		return mockMvc.perform(post("/api/v1/institutions/" + institution.id() + "/members/invitations")
			.session(institution.administrator().session())
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	private static String quoted(String value) {
		return (value != null) ? "\"" + value + "\"" : "null";
	}

	public static String uniqueEmail() {
		return "person-" + UUID.randomUUID() + "@civicdesk.test";
	}

	private static ResultActions asPlatformAdmin(MockMvc mockMvc, MockHttpSession platformAdmin,
			MockHttpServletRequestBuilder request) throws Exception {
		return mockMvc.perform(request.session(platformAdmin).with(csrf()).contentType(MediaType.APPLICATION_JSON));
	}

}
