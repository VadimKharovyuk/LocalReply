package dev.mailreply.mail;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Builds a plain-text RFC 5322 reply message (UTF-8, base64 body) without extra
 * dependencies. Header values are validated so user text can never inject headers.
 */
public final class ReplyMime {

    private static final Pattern RE_PREFIX = Pattern.compile("(?i)^\\s*re\\s*:.*");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s<>\"@,;]+@[^\\s<>\"@,;]+\\.[^\\s<>\"@,;]+$");
    /** Max source bytes per encoded-word so each stays under 75 characters. */
    private static final int WORD_BYTES = 42;

    private ReplyMime() {
    }

    public static boolean isEmail(String value) {
        return value != null && EMAIL.matcher(value.strip()).matches();
    }

    public static String replySubject(String original) {
        String subject = original == null ? "" : original.strip();
        return RE_PREFIX.matcher(subject).matches() ? subject : "Re: " + subject;
    }

    /**
     * @param from       sender address (the authenticated account)
     * @param to         recipient address only (no display name)
     * @param inReplyTo  Message-ID of the message being answered, may be blank
     * @param references earlier References header, may be blank
     */
    public static String build(String from, String to, String subject, String body,
                               String inReplyTo, String references) {
        requireAddress(from, "from");
        requireAddress(to, "to");
        StringBuilder out = new StringBuilder();
        out.append("From: ").append(from.strip()).append("\r\n");
        out.append("To: ").append(to.strip()).append("\r\n");
        out.append("Subject: ").append(encodeHeader(subject == null ? "" : subject)).append("\r\n");
        if (inReplyTo != null && !inReplyTo.isBlank()) {
            String id = headerSafe(inReplyTo, "In-Reply-To");
            out.append("In-Reply-To: ").append(id).append("\r\n");
            String refs = references == null || references.isBlank()
                    ? id
                    : headerSafe(references, "References") + " " + id;
            out.append("References: ").append(refs).append("\r\n");
        }
        out.append("MIME-Version: 1.0\r\n");
        out.append("Content-Type: text/plain; charset=UTF-8\r\n");
        out.append("Content-Transfer-Encoding: base64\r\n\r\n");
        String normalized = (body == null ? "" : body).replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\r\n");
        out.append(Base64.getMimeEncoder(76, new byte[]{'\r', '\n'})
                .encodeToString(normalized.getBytes(StandardCharsets.UTF_8)));
        return out.toString();
    }

    /** Gmail API expects the whole message as unpadded base64url. */
    public static String toRaw(String message) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(message.getBytes(StandardCharsets.UTF_8));
    }

    private static void requireAddress(String value, String name) {
        if (!isEmail(value)) {
            throw new IllegalArgumentException("Invalid " + name + " address");
        }
    }

    private static String headerSafe(String value, String name) {
        if (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Invalid " + name + " header");
        }
        return value.strip();
    }

    /** RFC 2047 encoded-words for non-ASCII subjects; plain ASCII is passed through. */
    static String encodeHeader(String value) {
        String text = headerSafe(value.replace('\t', ' '), "Subject");
        if (text.chars().allMatch(c -> c < 128)) {
            return text;
        }
        StringBuilder out = new StringBuilder();
        StringBuilder chunk = new StringBuilder();
        int bytes = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            String ch = new String(Character.toChars(cp));
            int len = ch.getBytes(StandardCharsets.UTF_8).length;
            if (bytes + len > WORD_BYTES) {
                appendWord(out, chunk);
                chunk.setLength(0);
                bytes = 0;
            }
            chunk.append(ch);
            bytes += len;
            i += Character.charCount(cp);
        }
        appendWord(out, chunk);
        return out.toString();
    }

    private static void appendWord(StringBuilder out, CharSequence chunk) {
        if (chunk.length() == 0) {
            return;
        }
        if (out.length() > 0) {
            out.append("\r\n ");
        }
        out.append("=?UTF-8?B?")
                .append(Base64.getEncoder().encodeToString(chunk.toString().getBytes(StandardCharsets.UTF_8)))
                .append("?=");
    }
}
