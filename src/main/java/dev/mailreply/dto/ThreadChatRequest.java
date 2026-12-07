package dev.mailreply.dto;

/**
 * Request to send a chat message about a thread.
 *
 * @param message the user's question
 * @param model   optional Ollama model; {@code null} means the configured default
 */
public record ThreadChatRequest(String message, String model) {
}
