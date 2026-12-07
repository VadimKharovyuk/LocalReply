package dev.mailreply.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * Request to send a chat message about a thread.
 *
 * @param message the user's question
 * @param model   optional Ollama model; {@code null} means the configured default
 * @param history optional earlier turns of this conversation (oldest first)
 */
public record ThreadChatRequest(
        @NotBlank(message = "message must not be blank") String message,
        String model,
        List<ChatTurn> history) {

    public ThreadChatRequest {
        history = history == null ? List.of() : List.copyOf(history);
    }
}
