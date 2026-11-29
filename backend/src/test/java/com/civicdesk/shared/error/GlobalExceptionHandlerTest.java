package com.civicdesk.shared.error;

import java.util.UUID;

import com.civicdesk.shared.web.RequestIdFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Exercises the error contract through a controller that exists only in this test. No Spring
 * context and no security are involved, so these checks are about the response shape alone.
 */
class GlobalExceptionHandlerTest {

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		this.mockMvc = MockMvcBuilders.standaloneSetup(new ProbeController())
			.setControllerAdvice(new GlobalExceptionHandler())
			.addFilters(new RequestIdFilter())
			.build();
	}

	@Test
	void validationFailureListsEachInvalidField() throws Exception {
		this.mockMvc
			.perform(post("/probe/items").contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.code").value("validation.failed"))
			.andExpect(jsonPath("$.errors[0].field").value("name"))
			.andExpect(jsonPath("$.errors[0].message").isNotEmpty())
			.andExpect(jsonPath("$.requestId").isNotEmpty());
	}

	@Test
	void validationFailureReportsEveryViolation() throws Exception {
		String tooLong = "x".repeat(21);
		this.mockMvc
			.perform(post("/probe/items").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\": \"\", \"label\": \"" + tooLong + "\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors", hasSize(2)));
	}

	@Test
	void unreadableBodyIsABadRequest() throws Exception {
		this.mockMvc.perform(post("/probe/items").contentType(MediaType.APPLICATION_JSON).content("{not json"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"))
			.andExpect(jsonPath("$.requestId").isNotEmpty());
	}

	@Test
	void malformedIdIsABadRequest() throws Exception {
		this.mockMvc.perform(get("/probe/items/not-a-uuid"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("request.invalid"));
	}

	@Test
	void notFoundCarriesTheDomainCodeAndMessage() throws Exception {
		this.mockMvc.perform(get("/probe/missing"))
			.andExpect(status().isNotFound())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("probe.not-found"))
			.andExpect(jsonPath("$.detail").value("No such probe."));
	}

	@Test
	void conflictCarriesTheDomainCode() throws Exception {
		this.mockMvc.perform(get("/probe/conflict"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("probe.conflict"));
	}

	@Test
	void unsupportedMethodIsReportedAsSuch() throws Exception {
		this.mockMvc.perform(post("/probe/missing"))
			.andExpect(status().isMethodNotAllowed())
			.andExpect(jsonPath("$.code").value("request.method-not-allowed"));
	}

	@Test
	void unexpectedFailureDoesNotLeakInternals() throws Exception {
		this.mockMvc.perform(get("/probe/boom"))
			.andExpect(status().isInternalServerError())
			.andExpect(jsonPath("$.code").value("internal.error"))
			.andExpect(jsonPath("$.detail").value("An unexpected error occurred."))
			.andExpect(content().string(not(containsString("secret_table"))))
			.andExpect(content().string(not(containsString("IllegalStateException"))));
	}

	@Test
	void requestIdInTheBodyMatchesTheResponseHeader() throws Exception {
		this.mockMvc.perform(get("/probe/missing").header(RequestIdFilter.HEADER, "trace-123"))
			.andExpect(jsonPath("$.requestId").value("trace-123"));
	}

	@RestController
	static class ProbeController {

		@PostMapping("/probe/items")
		String create(@Valid @RequestBody ProbeRequest request) {
			return request.name();
		}

		@GetMapping("/probe/items/{id}")
		String byId(@PathVariable UUID id) {
			return id.toString();
		}

		@GetMapping("/probe/missing")
		String missing() {
			throw new NotFoundException("probe.not-found", "No such probe.");
		}

		@GetMapping("/probe/conflict")
		String conflict() {
			throw new ConflictException("probe.conflict", "Probe is in the wrong state.");
		}

		@GetMapping("/probe/boom")
		String boom() {
			throw new IllegalStateException("could not execute statement: SELECT * FROM secret_table");
		}

	}

	record ProbeRequest(@NotBlank String name, @Size(max = 20) String label) {
	}

}
