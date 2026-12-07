package dev.mailreply.domain;

/**
 * How an inbox thread is classified by the local model.
 */
public enum Category {
    CLIENT,
    NEEDS_REPLY,
    INFO,
    OUTREACH_SPAM,
    OTHER
}
