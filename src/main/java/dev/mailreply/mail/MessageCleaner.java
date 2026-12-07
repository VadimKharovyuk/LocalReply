package dev.mailreply.mail;

import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Removes quoted history and "original message" blocks from plain-text mail.
 *
 * <p>This is a heuristic, not a full MIME quote parser. Its goal is to keep prompts
 * small and focused on the latest message.</p>
 */
@Component
public class MessageCleaner {

    private static final Pattern QUOTE_START = Pattern.compile(
            "(?im)^(on .+wrote:|-{2,}\\s*original message\\s*-{2,}|.*\\bнаписа(?:в|ла|ли)\\b.*:)\\s*$");

    public String clean(String raw, int maxChars) {
        if (raw == null || raw.isBlank()) {
            return "";
        }

        String text = raw.replace("\r\n", "\n").replace('\r', '\n');

        var matcher = QUOTE_START.matcher(text);
        if (matcher.find() && matcher.start() > 0) {
            text = text.substring(0, matcher.start());
        }

        text = text.lines()
                .filter(line -> !line.stripLeading().startsWith(">"))
                .collect(java.util.stream.Collectors.joining("\n"))
                .strip();

        if (maxChars > 0 && text.length() > maxChars) {
            return text.substring(0, maxChars) + "\n[…truncated]";
        }
        return text;
    }
}
