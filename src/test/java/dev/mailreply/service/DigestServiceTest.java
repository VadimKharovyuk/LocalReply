package dev.mailreply.service;

import dev.mailreply.domain.Category;
import dev.mailreply.domain.MailTriage;
import dev.mailreply.domain.MailTriageRepository;
import dev.mailreply.dto.DigestDto;
import dev.mailreply.mapper.MailTriageMapper;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DigestServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T08:00:00Z");

    private DigestService service(List<MailTriage> rows) {
        MailTriageRepository repository = mock(MailTriageRepository.class);
        when(repository.findAllByOrderByReceivedAtDescPriorityDesc()).thenReturn(rows);
        return new DigestService(repository, new MailTriageMapper(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static MailTriage row(String id, int hoursAgo, Category category, int priority, boolean needsReply) {
        return new MailTriage(id, "m-" + id, "From " + id, id + "@example.com", "Subject " + id, "model",
                NOW.minusSeconds(hoursAgo * 3600L), NOW, category, priority, needsReply, "summary " + id);
    }

    @Test
    void onlyThreadsInsideTheWindowAreCounted() {
        DigestDto digest = service(List.of(
                row("new", 2, Category.CLIENT, 3, false),
                row("old", 30, Category.CLIENT, 5, true))).build(24);

        assertEquals(1, digest.total());
        assertEquals(0, digest.needsReplyCount());
        assertEquals(24, digest.hours());
    }

    @Test
    void importantAreSortedByPriorityAndSpamIsExcluded() {
        DigestDto digest = service(List.of(
                row("a", 1, Category.CLIENT, 4, false),
                row("b", 2, Category.NEEDS_REPLY, 5, true),
                row("spam", 3, Category.OUTREACH_SPAM, 5, true),
                row("low", 4, Category.INFO, 2, false))).build(24);

        assertEquals(List.of("b", "a"), digest.important().stream().map(d -> d.threadId()).toList());
        assertEquals(4, digest.total());
        assertEquals(1L, digest.byCategory().get(Category.OUTREACH_SPAM));
    }

    @Test
    void needsReplyListDoesNotRepeatImportantThreads() {
        DigestDto digest = service(List.of(
                row("urgent", 1, Category.CLIENT, 5, true),
                row("normal", 2, Category.NEEDS_REPLY, 3, true))).build(24);

        assertEquals(2, digest.needsReplyCount());
        assertEquals(List.of("urgent"), digest.important().stream().map(d -> d.threadId()).toList());
        assertEquals(List.of("normal"), digest.needsReply().stream().map(d -> d.threadId()).toList());
    }

    @Test
    void hoursAreClamped() {
        DigestService service = service(List.of());
        assertEquals(1, service.build(0).hours());
        assertEquals(DigestService.MAX_HOURS, service.build(100000).hours());
    }
}
