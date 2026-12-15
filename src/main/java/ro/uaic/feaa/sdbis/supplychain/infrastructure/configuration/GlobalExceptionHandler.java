package ro.uaic.feaa.sdbis.supplychain.infrastructure.configuration;

import com.stripe.exception.SignatureVerificationException;
import jakarta.persistence.OptimisticLockException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.rest.webmvc.ResourceNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import ro.uaic.feaa.sdbis.supplychain.shared.exception.DomainValidationException;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Global REST Exception Handler conforming to RFC 7807 (ProblemDetail) specification (FIX REST-02).
 * Preserves property extensions ("error", "fieldErrors", "timestamp") for 100% compatibility.
 * Ensures appropriate Content-Type (defaults to JSON/Problem-JSON, or XML when explicitly requested).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private ProblemDetail formatProblemDetail(ProblemDetail pd) {
        String requestId = MDC.get(RequestCorrelationFilter.MDC_KEY);
        if (requestId != null && !requestId.isBlank()) {
            pd.setProperty("requestId", requestId);
        }
        try {
            var attrs = RequestContextHolder.getRequestAttributes();
            if (attrs instanceof ServletRequestAttributes servletAttrs) {
                HttpServletRequest request = servletAttrs.getRequest();
                HttpServletResponse response = servletAttrs.getResponse();
                if (response != null) {
                    String format = request != null ? request.getParameter("format") : null;
                    String accept = request != null ? request.getHeader("Accept") : null;
                    boolean wantsXml = (format != null && "xml".equalsIgnoreCase(format))
                            || (accept != null && accept.contains("xml") && !accept.contains("json") && !accept.contains("*/*"));
                    if (wantsXml) {
                        response.setContentType(MediaType.APPLICATION_PROBLEM_XML_VALUE);
                    } else {
                        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return pd;
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail handleResponseStatusException(ResponseStatusException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(ex.getStatusCode(), ex.getReason() != null ? ex.getReason() : ex.getMessage());
        pd.setTitle(ex.getStatusCode().toString());
        pd.setProperty("error", ex.getReason() != null ? ex.getReason() : ex.getMessage());
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Validation Failed");
        pd.setTitle("Validation Failed");
        pd.setProperty("error", "Validation Failed");
        pd.setProperty("timestamp", Instant.now());

        Map<String, String> fieldErrors = new HashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            String message = fieldError.getDefaultMessage() != null ? fieldError.getDefaultMessage() : "Invalid value";
            fieldErrors.merge(fieldError.getField(), message, (a, b) -> a + "; " + b);
        }
        pd.setProperty("fieldErrors", fieldErrors);
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleHttpMessageNotReadable(HttpMessageNotReadableException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                "Malformed JSON request body or invalid field format."
        );
        pd.setTitle("Malformed Request Body");
        pd.setProperty("error", "Bad Request");
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ProblemDetail handleMissingServletRequestParameter(MissingServletRequestParameterException ex) {
        String detail = String.format("Required query parameter '%s' (%s) is missing.",
                ex.getParameterName(), ex.getParameterType());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
        pd.setTitle("Missing Request Parameter");
        pd.setProperty("error", "Bad Request");
        pd.setProperty("paramName", ex.getParameterName());
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ProblemDetail handleMaxUploadSizeExceeded(MaxUploadSizeExceededException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "Uploaded file exceeds the maximum allowed payload size."
        );
        pd.setTitle("Payload Too Large");
        pd.setProperty("error", "Payload Too Large");
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ProblemDetail handleNoResourceFound(NoResourceFoundException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND,
                "Requested endpoint or resource was not found: " + ex.getResourcePath()
        );
        pd.setTitle("Resource Not Found");
        pd.setProperty("error", "Not Found");
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(ServletRequestBindingException.class)
    public ProblemDetail handleServletRequestBinding(ServletRequestBindingException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        pd.setTitle("Bad Request");
        pd.setProperty("error", "Bad Request");
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(ConstraintViolationException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        pd.setTitle("Constraint Violation");
        pd.setProperty("error", "Constraint Violation");
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(DomainValidationException.class)
    public ProblemDetail handleDomainValidation(DomainValidationException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        pd.setTitle(ex.getCodEroare());
        pd.setProperty("error", ex.getCodEroare());
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleMethodArgumentTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String paramName = ex.getName();
        String detail = String.format("Parameter '%s' with value '%s' could not be converted to required type '%s'.",
                paramName, ex.getValue(), ex.getRequiredType() != null ? ex.getRequiredType().getSimpleName() : "unknown");
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
        pd.setTitle("Invalid Parameter");
        pd.setProperty("error", "Bad Request");
        pd.setProperty("paramName", paramName);
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleIllegalArgument(IllegalArgumentException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        pd.setTitle("Bad Request");
        pd.setProperty("error", "Bad Request");
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ProblemDetail handleIllegalState(IllegalStateException ex) {
        log.error("Unhandled IllegalStateException: ", ex);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        pd.setTitle("Unprocessable Entity");
        pd.setProperty("error", "Unprocessable Entity");
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ProblemDetail handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.METHOD_NOT_ALLOWED, ex.getMessage());
        pd.setTitle("Method Not Allowed");
        pd.setProperty("error", "Method Not Allowed");
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ProblemDetail handleMediaTypeNotAcceptable(HttpMediaTypeNotAcceptableException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_ACCEPTABLE, ex.getMessage());
        pd.setTitle("Not Acceptable");
        pd.setProperty("error", "Not Acceptable");
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler({NoSuchElementException.class, ResourceNotFoundException.class})
    public ProblemDetail handleNoSuchElement(RuntimeException ex) {
        String detail = ex.getMessage() != null ? ex.getMessage() : "Requested resource was not found.";
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, detail);
        pd.setTitle("Resource Not Found");
        pd.setProperty("error", "Not Found");
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(BindException.class)
    public ProblemDetail handleBindException(BindException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Validation Failed");
        pd.setTitle("Validation Failed");
        pd.setProperty("error", "Validation Failed");
        pd.setProperty("timestamp", Instant.now());

        Map<String, String> fieldErrors = new HashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            String message = fieldError.getDefaultMessage() != null ? fieldError.getDefaultMessage() : "Invalid value";
            fieldErrors.merge(fieldError.getField(), message, (a, b) -> a + "; " + b);
        }
        pd.setProperty("fieldErrors", fieldErrors);
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(SignatureVerificationException.class)
    public ProblemDetail handleStripeSignatureVerification(SignatureVerificationException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        pd.setTitle("Invalid Stripe Signature");
        pd.setProperty("error", "Invalid Stripe Signature");
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ProblemDetail handleBadCredentials(BadCredentialsException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
        pd.setTitle("Unauthorized");
        pd.setProperty("error", "Unauthorized");
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler({SecurityException.class, AccessDeniedException.class})
    public ProblemDetail handleSecurityException(Exception ex) {
        String msg = ex.getMessage() != null ? ex.getMessage() : "Access denied.";
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, msg);
        pd.setTitle("Forbidden");
        pd.setProperty("error", "Forbidden");
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler({OptimisticLockingFailureException.class, OptimisticLockException.class})
    public ProblemDetail handleOptimisticLockException(Exception ex) {
        log.warn("Optimistic concurrency conflict detected: {}", ex.getMessage());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                "The resource was modified by a concurrent transaction. Please reload and retry the operation."
        );
        pd.setTitle("Concurrency Conflict");
        pd.setProperty("error", "Conflict");
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(DataAccessException.class)
    public ProblemDetail handleDataAccessException(DataAccessException ex) {
        String incidentId = UUID.randomUUID().toString();
        log.error("[Incident {}] Database access exception: {}", incidentId, ex.getMessage(), ex);

        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "A database error occurred. Incident reference: " + incidentId
        );
        pd.setTitle("Database Error");
        pd.setProperty("error", "Database Error");
        pd.setProperty("incidentId", incidentId);
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleGeneralException(Exception ex) {
        String incidentId = UUID.randomUUID().toString();
        log.error("[Incident {}] Unhandled server exception: {}", incidentId, ex.getMessage(), ex);

        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "An unexpected internal error occurred. Incident reference: " + incidentId
        );
        pd.setTitle("Internal Server Error");
        pd.setProperty("error", "Internal Server Error");
        pd.setProperty("incidentId", incidentId);
        pd.setProperty("timestamp", Instant.now());
        return formatProblemDetail(pd);
    }
}
