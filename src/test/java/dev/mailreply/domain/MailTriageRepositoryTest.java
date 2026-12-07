package dev.mailreply.domain;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The inbox list must stay chronological so background results never jump around.
 */
@DataJpaTest
@ActiveProfiles("test")
class MailTriageRepositoryTest {

    @Autowired
    private MailTriageRepository repository;

    @Test
    void sortsByDateFirstAndPrioritySecond() {
        Instant older = Instant.parse("2026-12-03T06:00:00Z");
        Instant newer = Instant.parse("2026-12-07T06:00:00Z");

        repository.save(triage("old-high", older, 4));
        repository.save(triage("new-low", newer, 2));
        repository.save(triage("new-high", newer, 5));

        List<String> ids = repository.findAllByOrderByReceivedAtDescPriorityDesc()
                .stream()
                .map(MailTriage::getThreadId)
                .toList();

        assertEquals(List.of("new-high", "new-low", "old-high"), ids);
    }

    private static MailTriage triage(String threadId, Instant receivedAt, int priority) {
        MailTriage triage = new MailTriage();
        triage.setThreadId(threadId);
        triage.setReceivedAt(receivedAt);
        triage.setAnalyzedAt(Instant.now());
        triage.setPriority(priority);
        triage.setCategory(Category.INFO);
        triage.setSummary("summary");
        return triage;
    }
}
