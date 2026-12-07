package dev.mailreply.dto;

import java.util.List;

/**
 * A whole Gmail thread rendered as cleaned plain text.
 */
public record ThreadView(String threadId, String subject, List<ThreadMessage> messages) {

    public ThreadView {
        messages = messages == null ? List.of() : List.copyOf(messages);
    }
}
