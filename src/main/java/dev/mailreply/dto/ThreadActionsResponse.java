package dev.mailreply.dto;

import java.util.List;

/**
 * Tasks, deadlines and amounts extracted from one thread.
 */
public record ThreadActionsResponse(List<ActionItem> items, String modelUsed) {
}
