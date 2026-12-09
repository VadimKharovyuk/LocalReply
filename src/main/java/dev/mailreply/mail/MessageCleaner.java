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

    /** Gmail's wrapped reply header: "вт, 24 нояб. 2026 г. в 16:52, Name <" or "Tue, Nov 24, 2026 at 4:52 PM Name <a@b>". */
    private static final Pattern DATE_QUOTE_START = Pattern.compile(
            "(?im)^(?:пн|вт|ср|чт|пт|сб|нд|вс|mon|tue|wed|thu|fri|sat|sun)[a-zа-яіїє.]*,.*\\b20\\d\\d\\b.*(?:<|@|:)\\s*$");

    /** Standard signature delimiter ("--" or "-- " alone on a line). Everything after it is a signature/disclaimer. */
    private static final Pattern SIGNATURE_DELIMITER = Pattern.compile("(?m)^--[ \\t]*$");

    public String clean(String raw, int maxChars) {
        if (raw == null || raw.isBlank()) {
            return "";
        }

        String text = raw.replace("\r\n", "\n").replace('\r', '\n');

        for (Pattern marker : new Pattern[]{QUOTE_START, DATE_QUOTE_START, SIGNATURE_DELIMITER}) {
            var matcher = marker.matcher(text);
            if (matcher.find() && matcher.start() > 0) {
                text = text.substring(0, matcher.start());
            }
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
