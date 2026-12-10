package com.civicdesk.institution;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static com.civicdesk.TestCsrf.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The HTTP contract of institution management: who may call it, what input is accepted, and
 * what comes back. The service is replaced by a mock, so no database is involved.
 */
@WebMvcTest(InstitutionController.class)
@Import(SecurityConfig.class)
class InstitutionControllerTest {

	private static final String BASE = InstitutionController.BASE_PATH;

	private static final UUID ID = UUID.fromString("0193a5c2-7d1e-7c3a-9f4b-2a6d8e1f0b3c");

	private static final String VALID_BODY = """
			{"code": "BOR", "name": "Bureau of Rehabilitation", "type": "STATUTORY_BODY"}
			""";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private InstitutionService service;

	private static Institution institution() {
		Institution institution = Institution.create("BOR", new InstitutionDetails("Bureau of Rehabilitation", null,
				null, InstitutionType.STATUTORY_BODY, null, null, null));
		ReflectionTestUtils.setField(institution, "id", ID);
		return institution;
	}

	/** Every endpoint of the controller, with a request that would succeed for an administrator. */
	static Stream<MockHttpServletRequestBuilder> everyEndpoint() {
		return Stream.of(get(BASE), get(BASE + "/" + ID), get(BASE + "/" + ID + "/status-history"),
				post(BASE).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY),
				put(BASE + "/" + ID).with(csrf()).contentType(MediaType.APPLICATION_JSON)
					.content("""
							{"code": "BOR", "name": "Bureau", "type": "STATUTORY_BODY", "version": 0}
							"""),
				post(BASE + "/" + ID + "/activate").with(csrf()).contentType(MediaType.APPLICATION_JSON),
				post(BASE + "/" + ID + "/reinstate").with(csrf()).contentType(MediaType.APPLICATION_JSON),
				post(BASE + "/" + ID + "/suspend").with(csrf()).contentType(MediaType.APPLICATION_JSON)
					.content("{\"reason\": \"Audit in progress\"}"),
				post(BASE + "/" + ID + "/deactivate").with(csrf()).contentType(MediaType.APPLICATION_JSON)
					.content("{\"reason\": \"Merged into another body\"}"));
	}

	// --- who may call it -------------------------------------------------------------------

	@ParameterizedTest
	@MethodSource("everyEndpoint")
	void anonymousCallerIsRejected(MockHttpServletRequestBuilder request) throws Exception {
		this.mockMvc.perform(request)
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("auth.unauthenticated"))
			.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
		verifyNoInteractions(this.service);
	}

	@ParameterizedTest
	@MethodSource("everyEndpoint")
	@WithMockUser(authorities = "some.other.permission")
	void signedInUserWithoutThePermissionIsForbidden(MockHttpServletRequestBuilder request) throws Exception {
		this.mockMvc.perform(request)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.forbidden"));
		verifyNoInteractions(this.service);
	}

	@ParameterizedTest
	@MethodSource("everyEndpoint")
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void platformAdministratorIsAllowed(MockHttpServletRequestBuilder request) throws Exception {
		Institution institution = institution();
		when(this.service.create(any(), any())).thenReturn(institution);
		when(this.service.get(any())).thenReturn(institution);
		when(this.service.update(any(), eq(0L), any(), any())).thenReturn(institution);
		when(this.service.activate(any())).thenReturn(institution);
		when(this.service.reinstate(any())).thenReturn(institution);
		when(this.service.suspend(any(), any())).thenReturn(institution);
		when(this.service.deactivate(any(), any())).thenReturn(institution);
		when(this.service.statusHistory(any())).thenReturn(List.of());
		when(this.service.search(any(), any(), any())).thenReturn(new PageImpl<>(List.of(institution)));

		this.mockMvc.perform(request).andExpect(status().is2xxSuccessful());
	}

	// --- creating --------------------------------------------------------------------------

	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void createReturnsTheNewInstitutionAndWhereToFindIt() throws Exception {
		when(this.service.create(any(), any())).thenReturn(institution());

		this.mockMvc.perform(post(BASE).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
			.andExpect(status().isCreated())
			.andExpect(header().string(HttpHeaders.LOCATION, BASE + "/" + ID))
			.andExpect(jsonPath("$.id").value(ID.toString()))
			.andExpect(jsonPath("$.code").value("BOR"))
			.andExpect(jsonPath("$.status").value("PENDING"))
			.andExpect(jsonPath("$.type").value("STATUTORY_BODY"))
			.andExpect(jsonPath("$.version").value(0));
	}

	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void codeIsAcceptedInAnyCaseAndPassedOnNormalised() throws Exception {
		when(this.service.create(any(), any())).thenReturn(institution());

		this.mockMvc
			.perform(post(BASE).with(csrf()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"code\": \"  ds-polonnaruwa \", \"name\": \"District Secretariat\", \"type\": \"OTHER\"}"))
			.andExpect(status().isCreated());

		verify(this.service).create(eq("DS-POLONNARUWA"), any());
	}

	@ParameterizedTest
	@MethodSource("invalidCreateBodies")
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void invalidInputIsRejectedNamingTheField(String body, String field) throws Exception {
		this.mockMvc.perform(post(BASE).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"))
			.andExpect(jsonPath("$.errors", hasSize(1)))
			.andExpect(jsonPath("$.errors[0].field").value(field));
		verifyNoInteractions(this.service);
	}

	static Stream<org.junit.jupiter.params.provider.Arguments> invalidCreateBodies() {
		String longName = "x".repeat(201);
		return Stream.of(arguments("{\"name\": \"N\", \"type\": \"OTHER\"}", "code"),
				arguments("{\"code\": \"A--B\", \"name\": \"N\", \"type\": \"OTHER\"}", "code"),
				arguments("{\"code\": \"A\", \"name\": \"N\", \"type\": \"OTHER\"}", "code"),
				arguments("{\"code\": \"1AB\", \"name\": \"N\", \"type\": \"OTHER\"}", "code"),
				arguments("{\"code\": \"ABCDEFGHIJKLMNOPQRSTU\", \"name\": \"N\", \"type\": \"OTHER\"}", "code"),
				arguments("{\"code\": \"BOR\", \"name\": \"  \", \"type\": \"OTHER\"}", "name"),
				arguments("{\"code\": \"BOR\", \"name\": \"" + longName + "\", \"type\": \"OTHER\"}", "name"),
				arguments("{\"code\": \"BOR\", \"name\": \"N\"}", "type"),
				arguments("{\"code\": \"BOR\", \"name\": \"N\", \"type\": \"OTHER\", \"contactEmail\": \"nope\"}",
						"contactEmail"));
	}

	private static org.junit.jupiter.params.provider.Arguments arguments(Object... values) {
		return org.junit.jupiter.params.provider.Arguments.of(values);
	}

	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void unknownInstitutionTypeIsABadRequest() throws Exception {
		this.mockMvc
			.perform(post(BASE).with(csrf()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"code\": \"BOR\", \"name\": \"N\", \"type\": \"SPACE_AGENCY\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));
	}

	/** See JsonOnlyWriteFilter: this is the guard against cross-site form posts. */
	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void aChangeWithoutTheJsonContentTypeIsRefused() throws Exception {
		this.mockMvc.perform(post(BASE + "/" + ID + "/activate"))
			.andExpect(status().isUnsupportedMediaType())
			.andExpect(jsonPath("$.code").value("request.unsupported-media-type"));
		this.mockMvc
			.perform(post(BASE).contentType(MediaType.APPLICATION_FORM_URLENCODED).content("code=BOR&name=N"))
			.andExpect(status().isUnsupportedMediaType());
		verifyNoInteractions(this.service);
	}

	// --- reading ---------------------------------------------------------------------------

	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void unknownInstitutionIsNotFound() throws Exception {
		when(this.service.get(ID)).thenThrow(new NotFoundException("institution.not-found", "No such institution."));

		this.mockMvc.perform(get(BASE + "/" + ID))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("institution.not-found"));
	}

	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void malformedIdIsABadRequest() throws Exception {
		this.mockMvc.perform(get(BASE + "/not-a-uuid"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));
	}

	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void listIsPagedWithAStableShape() throws Exception {
		when(this.service.search(any(), any(), any())).thenReturn(new PageImpl<>(List.of(institution())));

		this.mockMvc.perform(get(BASE))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].code").value("BOR"))
			.andExpect(jsonPath("$.page.totalElements").value(1))
			.andExpect(jsonPath("$.page.number").value(0));
	}

	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void listDefaultsToTwentyPerPageSortedByName() throws Exception {
		when(this.service.search(any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

		this.mockMvc.perform(get(BASE)).andExpect(status().isOk());

		Pageable pageable = capturedPageable();
		assertThat(pageable.getPageSize()).isEqualTo(20);
		assertThat(pageable.getSort().getOrderFor("name")).isNotNull();
	}

	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void pageSizeIsCappedAtOneHundred() throws Exception {
		when(this.service.search(any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

		this.mockMvc.perform(get(BASE).param("size", "5000")).andExpect(status().isOk());

		assertThat(capturedPageable().getPageSize()).isEqualTo(100);
	}

	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void filtersArePassedToTheService() throws Exception {
		when(this.service.search(any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

		this.mockMvc.perform(get(BASE).param("status", "SUSPENDED").param("q", "rehab")).andExpect(status().isOk());

		verify(this.service).search(eq(InstitutionStatus.SUSPENDED), eq("rehab"), any());
	}

	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void unknownStatusFilterIsABadRequest() throws Exception {
		this.mockMvc.perform(get(BASE).param("status", "FROZEN")).andExpect(status().isBadRequest());
	}

	// --- changing --------------------------------------------------------------------------

	@Test
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void updateRequiresTheVersionTheClientLastSaw() throws Exception {
		this.mockMvc
			.perform(put(BASE + "/" + ID).with(csrf()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"code\": \"BOR\", \"name\": \"Bureau\", \"type\": \"STATUTORY_BODY\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("version"));
		verifyNoInteractions(this.service);
	}

	@ParameterizedTest
	@MethodSource("actionsNeedingAReason")
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void suspendingAndDeactivatingRequireAReason(String action, String body) throws Exception {
		this.mockMvc.perform(post(BASE + "/" + ID + "/" + action).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest());
		verifyNoInteractions(this.service);
	}

	static Stream<org.junit.jupiter.params.provider.Arguments> actionsNeedingAReason() {
		return Stream.of(arguments("suspend", "{}"), arguments("suspend", "{\"reason\": \"   \"}"),
				arguments("suspend", ""), arguments("deactivate", "{}"), arguments("deactivate", "{\"reason\": \"\"}"));
	}

	private Pageable capturedPageable() {
		ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
		verify(this.service).search(any(), any(), pageable.capture());
		return pageable.getValue();
	}

}
