package dev.mailreply.mail;

import com.google.api.client.auth.oauth2.Credential;
import com.google.api.client.auth.oauth2.TokenResponseException;
import com.google.api.client.googleapis.json.GoogleJsonResponseException;
import com.google.api.client.http.HttpBackOffIOExceptionHandler;
import com.google.api.client.http.HttpBackOffUnsuccessfulResponseHandler;
import com.google.api.client.http.HttpRequestInitializer;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.util.ExponentialBackOff;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.model.Message;
import com.google.api.services.gmail.model.MessagePart;
import dev.mailreply.config.AppProperties;
import dev.mailreply.dto.MailHeader;
import dev.mailreply.dto.ReplyTarget;
import dev.mailreply.dto.ThreadMessage;
import dev.mailreply.dto.ThreadView;
import dev.mailreply.exception.GmailException;
import dev.mailreply.exception.NotAuthorizedException;
import dev.mailreply.exception.WriteDisabledException;
import org.jsoup.Jsoup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Minimal Gmail facade: read-only by default; with {@code app.google.write-enabled} it can
 * also send a reply and move a thread to Trash (never permanent deletion).
 *
 * <p>Uses {@code metadata} format for the inbox and {@code full} only when a thread is
 * opened. Message bodies are never written to the database.</p>
 */
@Component
public class GmailClient {

    private static final Logger log = LoggerFactory.getLogger(GmailClient.class);
    private static final String ME = "me";
    private static final String APPLICATION_NAME = "LocalReply";

    private static final Pattern FROM = Pattern.compile("^\\s*\"?([^\"<]*)\"?\\s*<([^>]+)>\\s*$");

    private final GoogleAuthService auth;
    private final MessageCleaner cleaner;
    private final AppProperties props;

    private final ThreadCache threadCache = new ThreadCache();

    private volatile NetHttpTransport transport;
    private volatile String myEmail;

    public GmailClient(GoogleAuthService auth, MessageCleaner cleaner, AppProperties props) {
        this.auth = auth;
        this.cleaner = cleaner;
        this.props = props;
    }

    /**
     * Latest inbox threads, one header per thread (Gmail returns the newest first).
     */
    public List<MailHeader> listInbox(String query, int maxMessages) {
        return listInbox(query, maxMessages, Map.of());
    }

    /**
     * Like {@link #listInbox(String, int)}, but a thread whose newest message id equals the one
     * in {@code knownMessageIds} (thread id to message id) is returned as a bare placeholder
     * (ids only) without another API call. This keeps frequent polling cheap: a quiet inbox
     * costs one {@code messages.list} request.
     */
    public List<MailHeader> listInbox(String query, int maxMessages, Map<String, String> knownMessageIds) {
        // The limit counts THREADS: Gmail lists messages, and many messages of one chatty thread
        // would otherwise leave only a handful of threads. Page until enough threads are found.
        int limit = Math.max(0, Math.min(maxMessages, 500));
        if (limit == 0) {
            return List.of();
        }
        int scanCap = Math.min(limit * 10, 2000);
        try {
            Gmail gmail = gmail();
            Map<String, MailHeader> byThread = new LinkedHashMap<>();
            String pageToken = null;
            int scanned = 0;
            do {
                var response = gmail.users().messages().list(ME)
                        .setQ(query)
                        .setMaxResults(100L)
                        .setPageToken(pageToken)
                        .execute();
                var refs = response.getMessages();
                if (refs == null || refs.isEmpty()) {
                    break;
                }
                for (Message ref : refs) {
                    scanned++;
                    if (ref.getThreadId() == null || ref.getId() == null
                            || byThread.containsKey(ref.getThreadId())) {
                        continue;
                    }
                    threadCache.noteLatest(ref.getThreadId(), ref.getId());
                    if (ref.getId().equals(knownMessageIds.get(ref.getThreadId()))) {
                        byThread.put(ref.getThreadId(),
                                new MailHeader(ref.getId(), ref.getThreadId(), "", "", "", null, ""));
                    } else {
                        Message message = gmail.users().messages().get(ME, ref.getId())
                                .setFormat("metadata")
                                .setMetadataHeaders(List.of("From", "Subject"))
                                .execute();
                        byThread.put(ref.getThreadId(), toHeader(message));
                    }
                    if (byThread.size() >= limit) {
                        break;
                    }
                }
                pageToken = response.getNextPageToken();
            } while (pageToken != null && byThread.size() < limit && scanned < scanCap);
            log.debug("Loaded {} inbox threads from {} messages", byThread.size(), scanned);
            return List.copyOf(byThread.values());
        } catch (TokenResponseException e) {
            throw authorizationFailure(e);
        } catch (IOException e) {
            throw new GmailException("Failed to load the Gmail inbox: " + e.getMessage(), e);
        }
    }

    /**
     * Ids of inbox threads that Gmail currently shows as unread (one cheap list call, no
     * per-message requests). Used to clear the "new" mark when a thread was read in Gmail.
     */
    public java.util.Set<String> unreadThreadIds(String query) {
        try {
            var response = gmail().users().messages().list(ME)
                    .setQ((query == null ? "" : query) + " is:unread")
                    .setMaxResults(500L)
                    .execute();
            java.util.Set<String> ids = new java.util.HashSet<>();
            if (response.getMessages() != null) {
                response.getMessages().forEach(m -> {
                    if (m.getThreadId() != null) {
                        ids.add(m.getThreadId());
                    }
                });
            }
            return ids;
        } catch (TokenResponseException e) {
            throw authorizationFailure(e);
        } catch (IOException e) {
            throw new GmailException("Failed to load unread threads: " + e.getMessage(), e);
        }
    }

    /**
     * Whole thread, cleaned and sorted oldest-first.
     */
    public ThreadView getThread(String threadId) {
        ThreadView cached = threadCache.get(threadId);
        if (cached != null) {
            return cached;
        }
        ThreadView fresh = loadThread(threadId);
        threadCache.put(threadId, fresh);
        return fresh;
    }

    private ThreadView loadThread(String threadId) {
        try {
            Gmail gmail = gmail();
            var thread = gmail.users().threads().get(ME, threadId)
                    .setFormat("full")
                    .execute();

            List<Message> raw = thread.getMessages() == null ? List.of() : new ArrayList<>(thread.getMessages());
            if (raw.isEmpty()) {
                return new ThreadView(threadId, "", List.of());
            }
            raw.sort(Comparator.comparingLong(GmailClient::internalDateMillis));

            String subject = headers(raw.get(0)).getOrDefault("subject", "");
            String myAddress = myEmail(gmail);
            int maxChars = Math.max(1, props.inbox().maxCharsPerMessage());

            List<ThreadMessage> messages = new ArrayList<>(raw.size());
            for (Message message : raw) {
                Map<String, String> messageHeaders = headers(message);
                String[] from = parseFrom(messageHeaders.getOrDefault("from", ""));
                messages.add(new ThreadMessage(
                        message.getId(),
                        from[0],
                        from[1],
                        internalDate(message),
                        cleaner.clean(extractText(message.getPayload()), maxChars),
                        from[1].equalsIgnoreCase(myAddress)));
            }
            return new ThreadView(threadId, subject, messages);
        } catch (TokenResponseException e) {
            throw authorizationFailure(e);
        } catch (IOException e) {
            throw new GmailException("Failed to load Gmail thread " + threadId + ": " + e.getMessage(), e);
        }
    }

    /** Who a reply would go to (Reply-To, else From of the last incoming message). */
    public ReplyTarget replyTarget(String threadId) {
        requireWrite();
        try {
            return target(gmail(), threadId).target();
        } catch (TokenResponseException e) {
            throw authorizationFailure(e);
        } catch (IOException e) {
            throw writeFailure("Failed to prepare the reply", e);
        }
    }

    /**
     * Sends {@code body} as a reply in the thread. The recipient is computed here from the
     * thread, never taken from the caller.
     *
     * @return the id of the sent message
     */
    public String sendReply(String threadId, String body) {
        requireWrite();
        if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("Reply text is empty");
        }
        try {
            Gmail gmail = gmail();
            ReplyContext context = target(gmail, threadId);
            String mime = ReplyMime.build(myEmail(gmail), context.target().to(), context.target().subject(),
                    body, context.messageId(), context.references());
            Message outgoing = new Message().setRaw(ReplyMime.toRaw(mime)).setThreadId(threadId);
            Message sent = gmail.users().messages().send(ME, outgoing).execute();
            threadCache.invalidate(threadId);
            log.info("Sent a reply in thread {}", threadId);
            return sent.getId();
        } catch (TokenResponseException e) {
            throw authorizationFailure(e);
        } catch (IOException e) {
            throw writeFailure("Failed to send the reply", e);
        }
    }

    /** Moves the thread to Gmail Trash (recoverable for 30 days). */
    public void trashThread(String threadId) {
        requireWrite();
        try {
            gmail().users().threads().trash(ME, threadId).execute();
            threadCache.invalidate(threadId);
            log.info("Moved thread {} to Trash", threadId);
        } catch (TokenResponseException e) {
            throw authorizationFailure(e);
        } catch (IOException e) {
            throw writeFailure("Failed to move the thread to Trash", e);
        }
    }

    /** Undoes {@link #trashThread}. */
    public void untrashThread(String threadId) {
        requireWrite();
        try {
            gmail().users().threads().untrash(ME, threadId).execute();
            threadCache.invalidate(threadId);
        } catch (TokenResponseException e) {
            throw authorizationFailure(e);
        } catch (IOException e) {
            throw writeFailure("Failed to restore the thread from Trash", e);
        }
    }

    private record ReplyContext(ReplyTarget target, String messageId, String references) {
    }

    private ReplyContext target(Gmail gmail, String threadId) throws IOException {
        var thread = gmail.users().threads().get(ME, threadId)
                .setFormat("metadata")
                .setMetadataHeaders(List.of("From", "Reply-To", "Subject", "Message-ID", "References"))
                .execute();
        List<Message> raw = thread.getMessages() == null ? List.of() : new ArrayList<>(thread.getMessages());
        if (raw.isEmpty()) {
            throw new IllegalArgumentException("Thread " + threadId + " has no messages");
        }
        raw.sort(Comparator.comparingLong(GmailClient::internalDateMillis));
        String me = myEmail(gmail);

        Message last = null;
        for (int i = raw.size() - 1; i >= 0 && last == null; i--) {
            if (!parseFrom(headers(raw.get(i)).getOrDefault("from", ""))[1].equalsIgnoreCase(me)) {
                last = raw.get(i);
            }
        }
        if (last == null) {
            throw new IllegalArgumentException("There is no incoming message in this thread to reply to");
        }
        Map<String, String> h = headers(last);
        String replyTo = h.getOrDefault("reply-to", "");
        String address = parseFrom(replyTo.isBlank() ? h.getOrDefault("from", "") : replyTo)[1];
        if (!ReplyMime.isEmail(address)) {
            throw new IllegalArgumentException("Cannot determine the recipient of this thread");
        }
        String subject = ReplyMime.replySubject(headers(raw.get(0)).getOrDefault("subject", ""));
        return new ReplyContext(new ReplyTarget(address.strip(), subject),
                h.getOrDefault("message-id", ""), h.getOrDefault("references", ""));
    }

    private void requireWrite() {
        if (!props.google().writeEnabled()) {
            throw new WriteDisabledException();
        }
    }

    private static RuntimeException writeFailure(String what, IOException e) {
        if (e instanceof GoogleJsonResponseException g && g.getStatusCode() == 403) {
            return new GmailException(what + ": Gmail не дозволяє цю дію. Натисніть «Вийти» і підключіть Gmail заново, "
                    + "щоб надати доступ на надсилання та видалення.", e);
        }
        return new GmailException(what + ": " + e.getMessage(), e);
    }

    /**
     * Drops per-session caches (for example the account address) after logout,
     * so a different Google account starts clean.
     */
    public void forgetSession() {
        myEmail = null;
        threadCache.clear();
    }

    private Gmail gmail() {
        Credential credential;
        try {
            credential = auth.credential();
        } catch (Exception e) {
            throw new NotAuthorizedException("Gmail is not authorized: " + e.getMessage());
        }
        if (credential == null) {
            throw new NotAuthorizedException();
        }
        return new Gmail.Builder(transport(), GsonFactory.getDefaultInstance(), resilient(credential))
                .setApplicationName(APPLICATION_NAME)
                .build();
    }

    /**
     * The default read timeout is only 20 s and nothing is retried, so a slow or flaky
     * connection fails a whole inbox analysis. Use longer timeouts and retry timeouts,
     * 429 and 5xx with exponential backoff (up to ~30 s per request).
     */
    private static HttpRequestInitializer resilient(Credential credential) {
        return request -> {
            credential.initialize(request);
            request.setConnectTimeout(30_000);
            request.setReadTimeout(60_000);
            request.setIOExceptionHandler(new HttpBackOffIOExceptionHandler(backOff()));
            var previous = request.getUnsuccessfulResponseHandler();
            var retry = new HttpBackOffUnsuccessfulResponseHandler(backOff())
                    .setBackOffRequired(response -> response.getStatusCode() >= 500
                            || response.getStatusCode() == 429);
            request.setUnsuccessfulResponseHandler((req, response, supportsRetry) ->
                    (previous != null && previous.handleResponse(req, response, supportsRetry))
                            || retry.handleResponse(req, response, supportsRetry));
        };
    }

    private static ExponentialBackOff backOff() {
        return new ExponentialBackOff.Builder()
                .setInitialIntervalMillis(500)
                .setMaxElapsedTimeMillis(30_000)
                .build();
    }

    private NetHttpTransport transport() {
        NetHttpTransport current = transport;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (transport == null) {
                transport = new NetHttpTransport();
            }
            return transport;
        }
    }

    private String myEmail(Gmail gmail) throws IOException {
        String cached = myEmail;
        if (cached == null) {
            cached = gmail.users().getProfile(ME).execute().getEmailAddress();
            myEmail = cached;
        }
        return cached;
    }

    private MailHeader toHeader(Message message) {
        Map<String, String> messageHeaders = headers(message);
        String[] from = parseFrom(messageHeaders.getOrDefault("from", ""));
        return new MailHeader(
                message.getId(),
                message.getThreadId(),
                from[0],
                from[1],
                messageHeaders.getOrDefault("subject", ""),
                internalDate(message),
                message.getSnippet() == null ? "" : message.getSnippet(),
                message.getLabelIds() != null && message.getLabelIds().contains("UNREAD"));
    }

    private static Map<String, String> headers(Message message) {
        Map<String, String> map = new HashMap<>();
        if (message.getPayload() != null && message.getPayload().getHeaders() != null) {
            message.getPayload().getHeaders().forEach(header -> {
                if (header.getName() != null) {
                    map.putIfAbsent(header.getName().toLowerCase(Locale.ROOT), header.getValue());
                }
            });
        }
        return map;
    }

    private static String[] parseFrom(String raw) {
        if (raw == null || raw.isBlank()) {
            return new String[]{"", ""};
        }
        var matcher = FROM.matcher(raw);
        if (!matcher.matches()) {
            return new String[]{"", raw.trim()};
        }
        String name = matcher.group(1).trim();
        if (name.length() >= 2 && name.startsWith("\"") && name.endsWith("\"")) {
            name = name.substring(1, name.length() - 1);
        }
        return new String[]{name, matcher.group(2).trim()};
    }

    /**
     * text/plain is preferred; HTML is converted to plain text only as a fallback.
     */
    private String extractText(MessagePart part) {
        String plain = findPart(part, "text/plain");
        if (!plain.isBlank()) {
            return plain;
        }
        String html = findPart(part, "text/html");
        return html.isBlank() ? "" : Jsoup.parse(html).wholeText();
    }

    private String findPart(MessagePart part, String mimeType) {
        if (part == null) {
            return "";
        }
        if (mimeType.equalsIgnoreCase(part.getMimeType())
                && part.getBody() != null
                && part.getBody().getData() != null) {
            String decoded = decodeBase64Url(part.getBody().getData());
            if (!decoded.isBlank()) {
                return decoded;
            }
        }
        if (part.getParts() != null) {
            for (MessagePart child : part.getParts()) {
                String found = findPart(child, mimeType);
                if (!found.isBlank()) {
                    return found;
                }
            }
        }
        return "";
    }

    private static String decodeBase64Url(String data) {
        String padded = data;
        int remainder = padded.length() % 4;
        if (remainder == 2) {
            padded += "==";
        } else if (remainder == 3) {
            padded += "=";
        }
        try {
            return new String(Base64.getUrlDecoder().decode(padded), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private static long internalDateMillis(Message message) {
        return message.getInternalDate() == null ? 0L : message.getInternalDate();
    }

    private static Instant internalDate(Message message) {
        return Instant.ofEpochMilli(internalDateMillis(message));
    }

    private static RuntimeException authorizationFailure(TokenResponseException e) {
        if (e.getStatusCode() == 401) {
            return new NotAuthorizedException(
                    "Google authorization expired or was revoked. Open /auth/login again.");
        }
        return new GmailException("Gmail API error " + e.getStatusCode() + ": " + e.getMessage(), e);
    }
}
