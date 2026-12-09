package dev.mailreply.mail;

import dev.mailreply.dto.ThreadMessage;
import dev.mailreply.dto.ThreadView;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class ThreadCacheTest {

    private static ThreadView thread(String id, String lastMessageId) {
        return new ThreadView(id, "Subject", List.of(
                new ThreadMessage(lastMessageId, "Name", "a@b.ua", Instant.now(), "text", false)));
    }

    @Test
    void returnsTheSameThreadWhileItIsFresh() {
        ThreadCache cache = new ThreadCache();
        ThreadView view = thread("t1", "m1");
        cache.put("t1", view);
        cache.noteLatest("t1", "m1");

        assertSame(view, cache.get("t1"));
    }

    @Test
    void aNewerMessageSeenInTheListingMakesTheEntryStale() {
        ThreadCache cache = new ThreadCache();
        cache.put("t1", thread("t1", "m1"));

        cache.noteLatest("t1", "m2");

        assertNull(cache.get("t1"));
    }

    @Test
    void invalidateAndClearDropEntries() {
        ThreadCache cache = new ThreadCache();
        cache.put("t1", thread("t1", "m1"));
        cache.put("t2", thread("t2", "m2"));

        cache.invalidate("t1");
        assertNull(cache.get("t1"));
        assertNotNull(cache.get("t2"));

        cache.clear();
        assertNull(cache.get("t2"));
    }

    @Test
    void keepsAtMostMaxThreads() {
        ThreadCache cache = new ThreadCache(3, Duration.ofMinutes(10));
        for (int i = 0; i < 20; i++) {
            cache.put("t" + i, thread("t" + i, "m" + i));
        }
        org.junit.jupiter.api.Assertions.assertTrue(cache.size() <= 3);
    }

    @Test
    void entriesExpire() throws Exception {
        ThreadCache cache = new ThreadCache(10, Duration.ofMillis(50));
        cache.put("t1", thread("t1", "m1"));
        Thread.sleep(200);
        assertNull(cache.get("t1"));
    }

    @Test
    void emptyThreadsAreNotCached() {
        ThreadCache cache = new ThreadCache();
        cache.put("t1", new ThreadView("t1", "", List.of()));
        assertNull(cache.get("t1"));
    }
}
