package dev.mailreply.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * Strongly typed view of the {@code app.*} configuration section.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Google google, Ollama ollama, Inbox inbox, Prefilter prefilter) {

    public record Google(Path clientSecretFile, Path tokensDir) {
    }

    public record Ollama(String baseUrl, String model, Boolean think, int numCtx, Duration timeout) {
    }

    public record Inbox(String query, int maxMessages, int maxCharsPerMessage,
                        int maxThreadChars, int analyzeBatchSize) {
    }

    public record Prefilter(List<String> spamKeywords, List<String> blockedSenders) {

        public Prefilter {
            spamKeywords = spamKeywords == null ? List.of() : List.copyOf(spamKeywords);
            blockedSenders = blockedSenders == null ? List.of() : List.copyOf(blockedSenders);
        }
    }
}
