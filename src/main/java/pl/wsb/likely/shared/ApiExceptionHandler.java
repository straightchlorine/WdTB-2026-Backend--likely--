package pl.wsb.likely.shared;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Turns every failure into application/problem+json with a stable {@code code}. Domain, validation,
 * conflict and server errors get plain English details written here, so no Hibernate or JDBC
 * message reaches the client.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    // Spring takes the HTTP status from the ProblemDetail and answers application/problem+json.
    @ExceptionHandler(DomainException.class)
    ProblemDetail domain(DomainException ex, WebRequest request) {
        ErrorCode code = ex.getCode();
        List<Map<String, String>> errors =
                ex.getField() == null ? null : List.of(error(ex.getField(), ex.getMessage()));

        return problemDetail(code, code.status(), ex.getMessage(), errors, request);
    }

    @ExceptionHandler({
        OptimisticLockingFailureException.class,
        DataIntegrityViolationException.class
    })
    ResponseEntity<Object> conflict(Exception ex, WebRequest request) {
        log.warn("Concurrent update refused on {}", path(request), ex);

        return problem(
                ErrorCode.CONCURRENT_UPDATE,
                HttpStatus.CONFLICT,
                "The data changed while the request was processed. Refresh and try again.",
                null,
                request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> unexpected(Exception ex, WebRequest request) {
        return internal(ex, request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        List<Map<String, String>> errors = new ArrayList<>();
        for (ObjectError e : ex.getBindingResult().getAllErrors()) {
            String field = e instanceof FieldError f ? f.getField() : e.getObjectName();
            errors.add(error(field, e.getDefaultMessage()));
        }

        return invalid("Request has invalid fields.", errors, request);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        List<Map<String, String>> errors = new ArrayList<>();
        for (var result : ex.getParameterValidationResults()) {
            String name = result.getMethodParameter().getParameterName();
            for (var e : result.getResolvableErrors()) {
                String field = e instanceof FieldError f ? f.getField() : name;
                errors.add(error(field, e.getDefaultMessage()));
            }
        }

        return invalid("Request has invalid parameters.", errors, request);
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(
            TypeMismatchException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        String name =
                ex instanceof MethodArgumentTypeMismatchException m
                        ? m.getName()
                        : ex.getPropertyName();

        return invalid(
                "A parameter has the wrong type.",
                List.of(error(name, "has the wrong type")),
                request);
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(
            MissingServletRequestParameterException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        return invalid(
                "A required parameter is missing.",
                List.of(error(ex.getParameterName(), "is required")),
                request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        return invalid("Request body is missing or not valid JSON.", null, request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotWritable(
            HttpMessageNotWritableException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        return internal(ex, request);
    }

    // Everything the base class handles on its own (404, 405, 415, ...) passes through here.
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex,
            Object body,
            HttpHeaders headers,
            HttpStatusCode statusCode,
            WebRequest request) {
        if (statusCode.is5xxServerError()) {
            return internal(ex, request);
        }

        ResponseEntity<Object> response =
                super.handleExceptionInternal(ex, body, headers, statusCode, request);

        if (response != null && response.getBody() instanceof ProblemDetail pd) {
            HttpStatus known = HttpStatus.resolve(statusCode.value());
            pd.setProperty("code", known == null ? "ERROR" : known.name());
            pd.setInstance(URI.create(path(request)));
        }

        return response;
    }

    private ResponseEntity<Object> invalid(
            String detail, List<Map<String, String>> errors, WebRequest request) {
        return problem(ErrorCode.VALIDATION, HttpStatus.BAD_REQUEST, detail, errors, request);
    }

    private ResponseEntity<Object> internal(Exception ex, WebRequest request) {
        log.error("Unexpected error on {}", path(request), ex);

        return problem(
                ErrorCode.INTERNAL,
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Unexpected error.",
                null,
                request);
    }

    private ResponseEntity<Object> problem(
            ErrorCode code,
            HttpStatus status,
            String detail,
            List<Map<String, String>> errors,
            WebRequest request) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problemDetail(code, status, detail, errors, request));
    }

    private ProblemDetail problemDetail(
            ErrorCode code,
            HttpStatus status,
            String detail,
            List<Map<String, String>> errors,
            WebRequest request) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setInstance(URI.create(path(request)));
        pd.setProperty("code", code.name());

        if (errors != null) {
            pd.setProperty("errors", errors);
        }

        return pd;
    }

    private static Map<String, String> error(String field, String message) {
        return Map.of("field", String.valueOf(field), "message", String.valueOf(message));
    }

    private static String path(WebRequest request) {
        return request instanceof ServletWebRequest r ? r.getRequest().getRequestURI() : "/";
    }
}
