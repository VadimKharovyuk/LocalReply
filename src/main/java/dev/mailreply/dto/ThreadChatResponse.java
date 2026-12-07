package dev.mailreply.dto;

/**
 * Response from thread chat: answer and missing info fields.
 */
public record ThreadChatResponse(
        String answer,
        String[] missingInfo,
        String modelUsed) {
}
