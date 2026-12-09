package dev.mailreply.dto;

import java.time.Instant;

/**
 * Lightweight Gmail message metadata used for the inbox listing.
 *
 * @param unread true when Gmail marks the message UNREAD
 */
public record MailHeader(
        String messageId,
        String threadId,
        String fromName,
        String fromEmail,
        String subject,
        Instant receivedAt,
        String snippet,
        boolean unread) {

    public MailHeader(String messageId, String threadId, String fromName, String fromEmail,
                      String subject, Instant receivedAt, String snippet) {
        this(messageId, threadId, fromName, fromEmail, subject, receivedAt, snippet, false);
    }
}
