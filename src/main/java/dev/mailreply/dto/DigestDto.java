package dev.mailreply.dto;

import dev.mailreply.domain.Category;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * "What matters" overview built from the cached triage rows. No model call is involved.
 *
 * @param important  priority 4-5 threads that are not spam, most urgent first
 * @param needsReply threads waiting for the user's answer that are not already in {@code important}
 */
public record DigestDto(
        Instant generatedAt,
        int hours,
        int total,
        int needsReplyCount,
        Map<Category, Long> byCategory,
        List<MailTriageDto> important,
        List<MailTriageDto> needsReply) {
}
