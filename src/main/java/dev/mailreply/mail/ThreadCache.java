package dev.mailreply.mail;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import dev.mailreply.dto.ThreadMessage;
import dev.mailreply.dto.ThreadView;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Short-lived, in-memory cache of opened threads, so opening a letter, generating a reply,
 * asking the bot and extracting actions do not each download the thread again.
 *
 * <p>Privacy: memory only (never written to disk or the database), at most
 * {@code maxThreads} entries, each dropped after {@code ttl}. Cleared on logout.</p>
 *
 * <p>Freshness: the inbox listing reports the newest message id of every thread
 * ({@link #noteLatest}). A cached thread is used only while its last message is that id,
 * so a new message in the thread makes the next open fetch it again.</p>
 */
final class ThreadCache {

    static final int DEFAULT_MAX_THREADS = 50;
    static final Duration DEFAULT_TTL = Duration.ofMinutes(10);
    /** Bound for the id map, which can see more threads than the cache holds. */
    private static final int MAX_LATEST = 5000;

    private final Cache<String, ThreadView> threads;
    private final Map<String, String> latest = new ConcurrentHashMap<>();

    ThreadCache() {
        this(DEFAULT_MAX_THREADS, DEFAULT_TTL);
    }

    ThreadCache(int maxThreads, Duration ttl) {
        this.threads = Caffeine.newBuilder()
                .maximumSize(maxThreads)
                .expireAfterWrite(ttl)
                .build();
    }

    /** Cached thread, or {@code null} when absent, expired or out of date. */
    ThreadView get(String threadId) {
        ThreadView view = threads.getIfPresent(threadId);
        if (view == null) {
            return null;
        }
        String known = latest.get(threadId);
        if (known != null && !known.equals(lastMessageId(view))) {
            threads.invalidate(threadId);
            return null;
        }
        return view;
    }

    void put(String threadId, ThreadView view) {
        if (view != null && !view.messages().isEmpty()) {
            threads.put(threadId, view);
        }
    }

    /** Newest message id of a thread as seen in the latest inbox listing. */
    void noteLatest(String threadId, String messageId) {
        if (threadId == null || threadId.isBlank() || messageId == null || messageId.isBlank()) {
            return;
        }
        if (latest.size() > MAX_LATEST) {
            latest.clear();
        }
        latest.put(threadId, messageId);
    }

    void invalidate(String threadId) {
        threads.invalidate(threadId);
        latest.remove(threadId);
    }

    void clear() {
        threads.invalidateAll();
        latest.clear();
    }

    long size() {
        threads.cleanUp();
        return threads.estimatedSize();
    }

    private static String lastMessageId(ThreadView view) {
        List<ThreadMessage> messages = view.messages();
        return Objects.toString(messages.get(messages.size() - 1).messageId(), "");
    }
}
