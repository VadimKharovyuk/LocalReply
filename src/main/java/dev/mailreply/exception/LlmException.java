package dev.mailreply.exception;

/**
 * Thrown when Ollama is unreachable or returns an unusable response.
 */
public class LlmException extends RuntimeException {

    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}
