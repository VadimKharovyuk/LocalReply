package dev.mailreply.dto;

import dev.mailreply.domain.Tone;
import jakarta.validation.constraints.NotBlank;

/**
 * Request body for draft generation.
 */
public record ReplyRequest(
        @NotBlank(message = "notes must not be blank") String notes,
        Tone tone,
        String language,
        String model) {
}
