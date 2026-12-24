package com.civicdesk.organization;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import com.civicdesk.shared.security.SecurityConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static com.civicdesk.TestCsrf.csrf;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Who may look at, and who may change, an institution's departments and locations.
 *
 * <p>The services are replaced by mocks, so this is about the permission each endpoint asks
 * for and the input it accepts. Whether the caller belongs to the institution at all is a
 * separate question, answered before these checks and tested in OrganizationApiIT.
 */
@WebMvcTest({ DepartmentController.class, LocationController.class })
@Import(SecurityConfig.class)
class OrganizationPermissionTest {

	private static final UUID INSTITUTION = UUID.fromString("0193a5c2-7d1e-7c3a-9f4b-2a6d8e1f0b3c");

	private static final UUID ID = UUID.fromString("0193a5c2-8888-7c3a-9f4b-2a6d8e1f0b3c");

	private static final String DEPARTMENTS = "/api/v1/institutions/" + INSTITUTION + "/departments";

	private static final String LOCATIONS = "/api/v1/institutions/" + INSTITUTION + "/locations";

	private static final String DEPARTMENT_BODY = "{\"code\": \"IT\", \"name\": \"Information Technology\"}";

	private static final String LOCATION_BODY = "{\"code\": \"HQ\", \"name\": \"Head Office\", \"type\": \"HEAD_OFFICE\"}";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private DepartmentService departments;

	@MockitoBean
	private LocationService locations;

	@BeforeEach
	void servicesAnswerNormally() {
		Department department = Department.create("IT", "Information Technology", null, null);
		ReflectionTestUtils.setField(department, "id", ID);
		Location location = Location.create("HQ", "Head Office", null, null, LocationType.HEAD_OFFICE, null, null,
				null);
		ReflectionTestUtils.setField(location, "id", ID);

		when(this.departments.create(any(), any(), any(), any(), any())).thenReturn(department);
		when(this.departments.get(any())).thenReturn(department);
		when(this.departments.search(any(), any(), any())).thenReturn(new PageImpl<>(List.of(department)));
		when(this.departments.update(any(), anyLong(), any(), any(), any(), any(), any())).thenReturn(department);
		when(this.departments.deactivate(any(), any())).thenReturn(department);
		when(this.departments.reactivate(any(), any())).thenReturn(department);
		when(this.locations.create(any(), any())).thenReturn(location);
		when(this.locations.get(any())).thenReturn(location);
		when(this.locations.search(any(), any(), any())).thenReturn(new PageImpl<>(List.of(location)));
		when(this.locations.update(any(), anyLong(), any(), any())).thenReturn(location);
		when(this.locations.deactivate(any(), any())).thenReturn(location);
		when(this.locations.reactivate(any(), any())).thenReturn(location);
	}

	static Stream<MockHttpServletRequestBuilder> reads() {
		return Stream.of(get(DEPARTMENTS), get(DEPARTMENTS + "/" + ID), get(LOCATIONS), get(LOCATIONS + "/" + ID));
	}

	static Stream<MockHttpServletRequestBuilder> changes() {
		return Stream.of(json(post(DEPARTMENTS)).content(DEPARTMENT_BODY),
				json(put(DEPARTMENTS + "/" + ID))
					.content("{\"code\": \"IT\", \"name\": \"Information Technology\", \"version\": 0}"),
				json(post(DEPARTMENTS + "/" + ID + "/deactivate")), json(post(DEPARTMENTS + "/" + ID + "/reactivate")),
				json(post(LOCATIONS)).content(LOCATION_BODY),
				json(put(LOCATIONS + "/" + ID))
					.content("{\"code\": \"HQ\", \"name\": \"Head Office\", \"type\": \"HEAD_OFFICE\", \"version\": 0}"),
				json(post(LOCATIONS + "/" + ID + "/deactivate")), json(post(LOCATIONS + "/" + ID + "/reactivate")));
	}

	static Stream<MockHttpServletRequestBuilder> everything() {
		return Stream.concat(reads(), changes());
	}

	/** A change, made by a member: every change is written to the audit log in their name. */
	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request) {
		return request.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.requestAttr(InstitutionAccess.REQUEST_ATTRIBUTE,
					new InstitutionAccess(INSTITUTION, UUID.randomUUID(), null, null, Set.of(), Set.of()));
	}

	// --- who may do what --------------------------------------------------------------------

	@ParameterizedTest
	@MethodSource("everything")
	void anonymousCallerIsRejected(MockHttpServletRequestBuilder request) throws Exception {
		this.mockMvc.perform(request).andExpect(status().isUnauthorized());
		verifyNoInteractions(this.departments, this.locations);
	}

	/** Signed in, but holding no permission in this institution (for example a member with no role). */
	@ParameterizedTest
	@MethodSource("everything")
	@WithMockUser(authorities = "institution.something.else")
	void aMemberWithoutAnyStructurePermissionCanDoNothing(MockHttpServletRequestBuilder request) throws Exception {
		this.mockMvc.perform(request)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.forbidden"));
		verifyNoInteractions(this.departments, this.locations);
	}

	@ParameterizedTest
	@MethodSource("reads")
	@WithMockUser(authorities = Authorities.INSTITUTION_STRUCTURE_VIEW)
	void aMemberWhoMayViewCanRead(MockHttpServletRequestBuilder request) throws Exception {
		this.mockMvc.perform(request).andExpect(status().isOk());
	}

	@ParameterizedTest
	@MethodSource("changes")
	@WithMockUser(authorities = Authorities.INSTITUTION_STRUCTURE_VIEW)
	void aMemberWhoMayOnlyViewCannotChangeAnything(MockHttpServletRequestBuilder request) throws Exception {
		this.mockMvc.perform(request)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("auth.forbidden"));
		verifyNoInteractions(this.departments, this.locations);
	}

	@ParameterizedTest
	@MethodSource("everything")
	@WithMockUser(authorities = { Authorities.INSTITUTION_STRUCTURE_VIEW, Authorities.INSTITUTION_STRUCTURE_MANAGE })
	void anAdministratorCanReadAndChange(MockHttpServletRequestBuilder request) throws Exception {
		this.mockMvc.perform(request).andExpect(status().is2xxSuccessful());
	}

	/** The platform permission is for the platform's own endpoints; it opens nothing in here. */
	@ParameterizedTest
	@MethodSource("everything")
	@WithMockUser(authorities = Authorities.PLATFORM_INSTITUTION_MANAGE)
	void thePlatformPermissionGrantsNothingInsideAnInstitution(MockHttpServletRequestBuilder request)
			throws Exception {
		this.mockMvc.perform(request).andExpect(status().isForbidden());
		verifyNoInteractions(this.departments, this.locations);
	}

	// --- input ------------------------------------------------------------------------------

	@Test
	@WithMockUser(authorities = Authorities.INSTITUTION_STRUCTURE_MANAGE)
	void creatingReturnsTheNewDepartmentAndWhereToFindIt() throws Exception {
		this.mockMvc.perform(json(post(DEPARTMENTS)).content("{\"code\": \" it \", \"name\": \"Information Technology\"}"))
			.andExpect(status().isCreated())
			.andExpect(header().string("Location", DEPARTMENTS + "/" + ID))
			.andExpect(jsonPath("$.id").value(ID.toString()))
			.andExpect(jsonPath("$.code").value("IT"))
			.andExpect(jsonPath("$.active").value(true));

		// The code reaches the service already normalised.
		verify(this.departments).create(eq("IT"), eq("Information Technology"), any(), any(), any());
	}

	@ParameterizedTest
	@MethodSource("invalidBodies")
	@WithMockUser(authorities = Authorities.INSTITUTION_STRUCTURE_MANAGE)
	void invalidInputIsRejectedNamingTheField(String path, String body, String field) throws Exception {
		this.mockMvc.perform(json(post(path)).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("validation.failed"))
			.andExpect(jsonPath("$.errors", hasSize(1)))
			.andExpect(jsonPath("$.errors[0].field").value(field));
		verifyNoInteractions(this.departments, this.locations);
	}

	static Stream<Arguments> invalidBodies() {
		return Stream.of(Arguments.of(DEPARTMENTS, "{\"name\": \"N\"}", "code"),
				Arguments.of(DEPARTMENTS, "{\"code\": \"I--T\", \"name\": \"N\"}", "code"),
				Arguments.of(DEPARTMENTS, "{\"code\": \"IT\", \"name\": \"  \"}", "name"),
				Arguments.of(LOCATIONS, "{\"code\": \"HQ\", \"name\": \"N\"}", "type"),
				Arguments.of(LOCATIONS, "{\"code\": \"H\", \"name\": \"N\", \"type\": \"CENTRE\"}", "code"));
	}

	@Test
	@WithMockUser(authorities = Authorities.INSTITUTION_STRUCTURE_MANAGE)
	void anUpdateMustSayWhichVersionItIsBasedOn() throws Exception {
		this.mockMvc.perform(json(put(DEPARTMENTS + "/" + ID)).content(DEPARTMENT_BODY))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("version"));
		this.mockMvc.perform(json(put(LOCATIONS + "/" + ID)).content(LOCATION_BODY))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("version"));
	}

	@Test
	@WithMockUser(authorities = Authorities.INSTITUTION_STRUCTURE_MANAGE)
	void anUnknownLocationTypeIsABadRequest() throws Exception {
		this.mockMvc.perform(json(post(LOCATIONS)).content("{\"code\": \"HQ\", \"name\": \"N\", \"type\": \"MOON_BASE\"}"))
			.andExpect(status().isBadRequest());
	}

	@Test
	@WithMockUser(authorities = Authorities.INSTITUTION_STRUCTURE_VIEW)
	void listsArePagedWithAStableShape() throws Exception {
		this.mockMvc.perform(get(LOCATIONS).param("active", "true").param("q", "head"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].type").value("HEAD_OFFICE"))
			.andExpect(jsonPath("$.page.totalElements").value(1));

		verify(this.locations).search(eq(true), eq("head"), any());
	}

}
