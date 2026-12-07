package dev.mailreply.dto;

/**
 * One chat-capable model installed in Ollama.
 */
public record OllamaModelDto(
        String name,
        long sizeBytes,
        String parameterSize,
        String family) {
}
