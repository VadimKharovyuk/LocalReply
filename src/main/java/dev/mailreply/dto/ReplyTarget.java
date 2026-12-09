package dev.mailreply.dto;

/**
 * Who a reply to the thread would go to, and with which subject.
 */
public record ReplyTarget(String to, String subject) {
}
