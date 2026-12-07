package dev.mailreply.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Objects;

/**
 * Structured response of the reply prompt.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ReplyDraft(
        String draft,
        @JsonProperty("missing_info") List<String> missingInfo) {

    public ReplyDraft {
        missingInfo = missingInfo == null
                ? List.of()
                : missingInfo.stream().filter(Objects::nonNull).toList();
    }
}
