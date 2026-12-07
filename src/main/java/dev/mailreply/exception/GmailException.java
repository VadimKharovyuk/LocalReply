package dev.mailreply.exception;

/**
 * Any unexpected Gmail API failure.
 */
public class GmailException extends RuntimeException {

    public GmailException(String message) {
        super(message);
    }

    public GmailException(String message, Throwable cause) {
        super(message, cause);
    }
}
