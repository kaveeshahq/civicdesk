package com.civicdesk.shared.error;

import java.util.List;
import java.util.Map;

import com.civicdesk.shared.storage.DocumentStorageException;
import com.civicdesk.shared.web.RequestIdFilter;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every failure into one response shape: an RFC 9457 problem document with two extra
 * members, {@code code} (stable, machine-readable) and {@code requestId} (for finding the
 * request in the logs). Validation failures also carry an {@code errors} list.
 *
 * <p>Nothing here may copy exception messages from infrastructure (SQL, stack traces) into a
 * response. Only {@link DomainException} messages, which are written for clients, pass through.
 */
@RestControllerAdvice
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	static final String CODE = "code";

	static final String REQUEST_ID = "requestId";

	static final String ERRORS = "errors";

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	private final AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();

	@ExceptionHandler(DomainException.class)
	ResponseEntity<Object> handleDomain(DomainException ex, WebRequest request) {
		return problem(ex, ex.status(), ex.code(), ex.getMessage(), request);
	}

	@ExceptionHandler(ConstraintViolationException.class)
	ResponseEntity<Object> handleConstraintViolation(ConstraintViolationException ex, WebRequest request) {
		List<Map<String, String>> errors = ex.getConstraintViolations()
			.stream()
			.map((violation) -> fieldError(violation.getPropertyPath().toString(), violation.getMessage()))
			.toList();
		ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request validation failed.");
		body.setProperty(CODE, "validation.failed");
		body.setProperty(ERRORS, errors);
		return handleExceptionInternal(ex, body, new HttpHeaders(), HttpStatus.BAD_REQUEST, request);
	}

	/** Two people saved the same record at the same moment; the second one is told to retry. */
	@ExceptionHandler(OptimisticLockingFailureException.class)
	ResponseEntity<Object> handleConcurrentChange(OptimisticLockingFailureException ex, WebRequest request) {
		return problem(ex, HttpStatus.CONFLICT, "resource.stale-version",
				"The record was changed by someone else at the same time. Reload it and try again.", request);
	}

	@ExceptionHandler(AuthenticationException.class)
	ResponseEntity<Object> handleAuthentication(AuthenticationException ex, WebRequest request) {
		return unauthenticated(ex, request);
	}

	/**
	 * A request that changes something arrived without a valid CSRF token. This is reported on
	 * its own, and not as "not signed in" or "no permission", because the fix is different:
	 * fetch a token and send it in the {@code X-XSRF-TOKEN} header.
	 */
	@ExceptionHandler(CsrfException.class)
	ResponseEntity<Object> handleCsrf(CsrfException ex, WebRequest request) {
		return problem(ex, HttpStatus.FORBIDDEN, "auth.csrf-token-invalid",
				"The request is missing a valid CSRF token. Fetch one and send it in the X-XSRF-TOKEN header.",
				request);
	}

	@ExceptionHandler(AccessDeniedException.class)
	ResponseEntity<Object> handleAccessDenied(AccessDeniedException ex, WebRequest request) {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || this.trustResolver.isAnonymous(authentication)) {
			return unauthenticated(ex, request);
		}
		return problem(ex, HttpStatus.FORBIDDEN, "auth.forbidden", "You do not have permission to perform this action.",
				request);
	}

	/** An upload that could not be read as one: cut off half way, or not put together properly. */
	@ExceptionHandler(MultipartException.class)
	ResponseEntity<Object> handleUnreadableUpload(MultipartException ex, WebRequest request) {
		return problem(ex, HttpStatus.BAD_REQUEST, "request.invalid", "The upload could not be read.", request);
	}

	/**
	 * The storage that keeps uploaded files did not answer. Nothing is wrong with the request,
	 * so the caller is told to try again and the cause goes to the log.
	 */
	@ExceptionHandler(DocumentStorageException.class)
	ResponseEntity<Object> handleStorageFailure(DocumentStorageException ex, WebRequest request) {
		log.error("File storage failure", ex);
		return problem(ex, HttpStatus.SERVICE_UNAVAILABLE, "storage.unavailable",
				"The file storage is not available at the moment. Try again shortly.", request);
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
		log.error("Unhandled exception", ex);
		return problem(ex, HttpStatus.INTERNAL_SERVER_ERROR, "internal.error", "An unexpected error occurred.",
				request);
	}

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		List<Map<String, String>> errors = ex.getBindingResult()
			.getFieldErrors()
			.stream()
			.map((error) -> fieldError(error.getField(), error.getDefaultMessage()))
			.toList();
		ProblemDetail body = ProblemDetail.forStatusAndDetail(status, "Request validation failed.");
		body.setProperty(CODE, "validation.failed");
		body.setProperty(ERRORS, errors);
		return handleExceptionInternal(ex, body, headers, status, request);
	}

	/** The server refused the upload for its size before any of the application's own checks ran. */
	@Override
	protected ResponseEntity<Object> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		ProblemDetail body = ProblemDetail.forStatusAndDetail(status, "The file is larger than is accepted.");
		body.setProperty(CODE, "file.too-large");
		return handleExceptionInternal(ex, body, headers, status, request);
	}

	/**
	 * Every response built by this class or its parent passes through here, so this is the one
	 * place that guarantees {@code code} and {@code requestId} are present.
	 */
	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
			HttpStatusCode statusCode, WebRequest request) {
		ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
		if (response != null && response.getBody() instanceof ProblemDetail problem) {
			Map<String, Object> properties = problem.getProperties();
			if (properties == null || !properties.containsKey(CODE)) {
				problem.setProperty(CODE, defaultCode(statusCode));
			}
			problem.setProperty(REQUEST_ID, RequestIdFilter.currentRequestId());
		}
		return response;
	}

	private ResponseEntity<Object> unauthenticated(Exception ex, WebRequest request) {
		return problem(ex, HttpStatus.UNAUTHORIZED, "auth.unauthenticated", "Authentication is required.", request);
	}

	private ResponseEntity<Object> problem(Exception ex, HttpStatus status, String code, String detail,
			WebRequest request) {
		ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
		body.setProperty(CODE, code);
		return handleExceptionInternal(ex, body, new HttpHeaders(), status, request);
	}

	private static Map<String, String> fieldError(String field, String message) {
		return Map.of("field", field, "message", (message != null) ? message : "is invalid");
	}

	private static String defaultCode(HttpStatusCode status) {
		return switch (status.value()) {
			case 400 -> "request.invalid";
			case 404 -> "resource.not-found";
			case 405 -> "request.method-not-allowed";
			case 406 -> "request.not-acceptable";
			case 415 -> "request.unsupported-media-type";
			default -> status.is5xxServerError() ? "internal.error" : "request.rejected";
		};
	}

}
