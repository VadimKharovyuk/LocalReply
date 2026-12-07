package dev.mailreply.service;

import dev.mailreply.config.AppProperties;
import dev.mailreply.dto.MailHeader;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * Cheap deterministic checks that run before any LLM call.
 */
@Component
public class Prefilter {

    private final List<String> spamKeywords;
    private final List<String> blockedSenders;

    public Prefilter(AppProperties props) {
        AppProperties.Prefilter cfg = props.prefilter();
        this.spamKeywords = cfg == null ? List.of() : cfg.spamKeywords();
        this.blockedSenders = cfg == null ? List.of() : cfg.blockedSenders();
    }

    public boolean isOutreach(MailHeader header) {
        String haystack = (nullToEmpty(header.subject()) + " " + nullToEmpty(header.snippet()))
                .toLowerCase(Locale.ROOT);

        boolean keywordMatch = spamKeywords.stream()
                .filter(keyword -> keyword != null && !keyword.isBlank())
                .map(keyword -> keyword.toLowerCase(Locale.ROOT))
                .anyMatch(haystack::contains);

        boolean senderMatch = header.fromEmail() != null && blockedSenders.stream()
                .filter(sender -> sender != null && !sender.isBlank())
                .anyMatch(sender -> sender.equalsIgnoreCase(header.fromEmail()));

        return keywordMatch || senderMatch;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
