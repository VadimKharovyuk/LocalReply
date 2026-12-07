package dev.mailreply.service;

import dev.mailreply.config.AppProperties;
import dev.mailreply.dto.MailHeader;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrefilterTest {

    private final Prefilter prefilter = new Prefilter(new AppProperties(
            new AppProperties.Google(Path.of("client.json"), Path.of("tokens")),
            new AppProperties.Ollama("http://localhost:11434", "test", false, 1024, Duration.ofSeconds(5)),
            new AppProperties.Inbox("in:inbox", 10, 1000, 3000, 5),
            new AppProperties.Prefilter(List.of("dofollow"), List.of("spam@example.com"))));

    @Test
    void matchesSpamKeywordCaseInsensitively() {
        assertTrue(prefilter.isOutreach(header("x@example.com", "Buy DoFollow links", "cheap")));
    }

    @Test
    void matchesBlockedSender() {
        assertTrue(prefilter.isOutreach(header("spam@example.com", "Hello", "")));
    }

    @Test
    void allowsRegularMail() {
        assertFalse(prefilter.isOutreach(header("client@example.com", "Project update", "Can we meet?")));
    }

    private static MailHeader header(String from, String subject, String snippet) {
        return new MailHeader("m1", "t1", "Sender", from, subject, Instant.now(), snippet);
    }
}
