package dev.mailreply.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * Strongly typed view of the {@code app.*} configuration section.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Google google, Ollama ollama, Inbox inbox, Prefilter prefilter) {

    /**
     * @param writeEnabled opt-in: also request the Gmail scope that allows sending a reply
     *                     and moving threads to Trash. Off by default (read-only).
     */
    public record Google(Path clientSecretFile, Path tokensDir, boolean writeEnabled) {

        // Several constructors: tell Spring Boot which one binds the properties.
        @ConstructorBinding
        public Google(Path clientSecretFile, Path tokensDir, boolean writeEnabled) {
            this.clientSecretFile = clientSecretFile;
            this.tokensDir = tokensDir;
            this.writeEnabled = writeEnabled;
        }

        public Google(Path clientSecretFile, Path tokensDir) {
            this(clientSecretFile, tokensDir, false);
        }
    }

    public record Ollama(String baseUrl, String model, Boolean think, int numCtx, Duration timeout) {
    }

    /**
     * @param prefetchCount how many of the newest unread threads are loaded into the in-memory
     *                      cache after each analysis run, so opening them is instant (0 = off)
     */
    public record Inbox(String query, int maxMessages, int maxCharsPerMessage,
                        int maxThreadChars, int analyzeBatchSize, int prefetchCount) {

        // Several constructors: tell Spring Boot which one binds the properties.
        @ConstructorBinding
        public Inbox(String query, int maxMessages, int maxCharsPerMessage,
                     int maxThreadChars, int analyzeBatchSize, int prefetchCount) {
            this.query = query;
            this.maxMessages = maxMessages;
            this.maxCharsPerMessage = maxCharsPerMessage;
            this.maxThreadChars = maxThreadChars;
            this.analyzeBatchSize = analyzeBatchSize;
            this.prefetchCount = prefetchCount;
        }

        public Inbox(String query, int maxMessages, int maxCharsPerMessage,
                     int maxThreadChars, int analyzeBatchSize) {
            this(query, maxMessages, maxCharsPerMessage, maxThreadChars, analyzeBatchSize, 0);
        }
    }

    public record Prefilter(List<String> spamKeywords, List<String> blockedSenders) {

        public Prefilter {
            spamKeywords = spamKeywords == null ? List.of() : List.copyOf(spamKeywords);
            blockedSenders = blockedSenders == null ? List.of() : List.copyOf(blockedSenders);
        }
    }
}
