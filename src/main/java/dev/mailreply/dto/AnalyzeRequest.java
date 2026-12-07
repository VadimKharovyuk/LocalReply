package dev.mailreply.dto;

/**
 * Optional body for the analyze endpoint. When {@code model} is blank the
 * configured default ({@code app.ollama.model}) is used.
 */
public record AnalyzeRequest(String model) {
}
