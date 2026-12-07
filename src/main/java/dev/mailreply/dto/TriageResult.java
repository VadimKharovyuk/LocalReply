package dev.mailreply.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.mailreply.domain.Category;

/**
 * Structured response of the triage prompt.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TriageResult(
        Category category,
        int priority,
        @JsonProperty("needs_reply") boolean needsReply,
        String summary) {
}
