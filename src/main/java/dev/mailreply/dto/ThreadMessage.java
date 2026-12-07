package dev.mailreply.dto;

import java.time.Instant;

/**
 * One cleaned message inside a thread. Bodies live only in memory / the response.
 */
public record ThreadMessage(
        String messageId,
        String fromName,
        String fromEmail,
        Instant date,
        String text,
        boolean fromMe) {
}
