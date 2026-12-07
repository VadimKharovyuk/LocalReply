package dev.mailreply.dto;

/**
 * Current OAuth / model status shown by the UI.
 */
public record StatusDto(boolean authorized, boolean configured, String model) {
}
