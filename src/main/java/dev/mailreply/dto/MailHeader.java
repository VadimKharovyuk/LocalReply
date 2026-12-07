package dev.mailreply.dto;

import java.time.Instant;

/**
 * Lightweight Gmail message metadata used for the inbox listing.
 */
public record MailHeader(
        String messageId,
        String threadId,
        String fromName,
        String fromEmail,
        String subject,
        Instant receivedAt,
        String snippet) {
}
