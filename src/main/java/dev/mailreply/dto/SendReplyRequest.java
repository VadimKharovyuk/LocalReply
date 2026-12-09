package dev.mailreply.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * The user's explicit "send" click. {@code to} must match the server-computed target and
 * {@code confirm} must be true, so nothing is ever sent by accident.
 */
public record SendReplyRequest(@NotBlank String body, @NotBlank String to, boolean confirm) {
}
