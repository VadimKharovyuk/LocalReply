package dev.mailreply.exception;

/**
 * Thrown when Gmail credentials are missing or expired.
 */
public class NotAuthorizedException extends RuntimeException {

    public NotAuthorizedException() {
        this("Gmail is not authorized. Open /auth/login first.");
    }

    public NotAuthorizedException(String message) {
        super(message);
    }
}
