package dev.mailreply.dto;

import dev.mailreply.domain.Category;

import java.time.Instant;

/**
 * API representation of a cached triage row.
 */
public record MailTriageDto(
        String threadId,
        String lastMessageId,
        String fromName,
        String fromEmail,
        String subject,
        String model,
        Instant receivedAt,
        Instant analyzedAt,
        Category category,
        int priority,
        boolean needsReply,
        String summary,
        boolean unread) {
}
