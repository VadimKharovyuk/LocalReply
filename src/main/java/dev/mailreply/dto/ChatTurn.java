package dev.mailreply.dto;

/**
 * One earlier turn of the thread chat, sent back by the UI so follow-up questions work.
 *
 * @param role    {@code "user"} or {@code "assistant"}; anything else is ignored
 * @param content the message text
 */
public record ChatTurn(String role, String content) {
}
