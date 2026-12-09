package dev.mailreply.exception;

/**
 * Sending or deleting was requested while the app runs in read-only mode.
 */
public class WriteDisabledException extends RuntimeException {

    public WriteDisabledException() {
        super("Надсилання та видалення вимкнено. Увімкніть app.google.write-enabled=true і підключіть Gmail заново.");
    }
}
