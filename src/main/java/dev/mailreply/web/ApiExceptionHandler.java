package dev.mailreply.web;

import dev.mailreply.exception.GmailException;
import dev.mailreply.exception.LlmException;
import dev.mailreply.exception.NotAuthorizedException;
import dev.mailreply.exception.WriteDisabledException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Converts service exceptions into small JSON errors for the local UI.
 */
@RestControllerAdvice(assignableTypes = ApiController.class)
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(NotAuthorizedException.class)
    public ResponseEntity<Map<String, Object>> notAuthorized(NotAuthorizedException e) {
        return error(HttpStatus.UNAUTHORIZED, "not_authorized", e.getMessage());
    }

    @ExceptionHandler(WriteDisabledException.class)
    public ResponseEntity<Map<String, Object>> writeDisabled(WriteDisabledException e) {
        return error(HttpStatus.FORBIDDEN, "write_disabled", e.getMessage());
    }

    @ExceptionHandler(GmailException.class)
    public ResponseEntity<Map<String, Object>> gmail(GmailException e) {
        log.warn("Gmail request failed: {}", e.getMessage());
        return error(HttpStatus.BAD_GATEWAY, "gmail_error", e.getMessage());
    }

    @ExceptionHandler(LlmException.class)
    public ResponseEntity<Map<String, Object>> ollama(LlmException e) {
        log.warn("Ollama request failed: {}", e.getMessage());
        return error(HttpStatus.BAD_GATEWAY, "llm_error", e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> validation(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(fieldError -> fieldError.getField() + ": " + fieldError.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return error(HttpStatus.BAD_REQUEST, "validation_error", message);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> unreadable(HttpMessageNotReadableException e) {
        return error(HttpStatus.BAD_REQUEST, "invalid_request", "Request body is missing or malformed");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> illegalArgument(IllegalArgumentException e) {
        return error(HttpStatus.BAD_REQUEST, "invalid_request", e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> unexpected(Exception e) {
        log.error("Unexpected API error", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "internal_error", "Unexpected server error");
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(Map.of(
                "error", code,
                "message", Objects.toString(message, code)));
    }
}
