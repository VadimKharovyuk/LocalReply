package dev.mailreply.dto;

/**
 * Current OAuth / model status shown by the UI.
 *
 * @param canWrite true when send / move-to-Trash is enabled ({@code app.google.write-enabled})
 */
public record StatusDto(boolean authorized, boolean configured, String model, boolean canWrite) {
}
