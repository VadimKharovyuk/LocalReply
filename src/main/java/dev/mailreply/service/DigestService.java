package dev.mailreply.service;

import dev.mailreply.domain.Category;
import dev.mailreply.domain.MailTriage;
import dev.mailreply.domain.MailTriageRepository;
import dev.mailreply.dto.DigestDto;
import dev.mailreply.mapper.MailTriageMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the morning digest from already analyzed threads: instant, no model, no Gmail call.
 */
@Service
public class DigestService {

    static final int MIN_HOURS = 1;
    static final int MAX_HOURS = 24 * 14;
    private static final int IMPORTANT_PRIORITY = 4;

    private final MailTriageRepository repository;
    private final MailTriageMapper mapper;
    private final Clock clock;

    @Autowired
    public DigestService(MailTriageRepository repository, MailTriageMapper mapper) {
        this(repository, mapper, Clock.systemUTC());
    }

    DigestService(MailTriageRepository repository, MailTriageMapper mapper, Clock clock) {
        this.repository = repository;
        this.mapper = mapper;
        this.clock = clock;
    }

    public DigestDto build(int hours) {
        int window = Math.max(MIN_HOURS, Math.min(MAX_HOURS, hours));
        Instant now = clock.instant();
        Instant since = now.minus(Duration.ofHours(window));

        List<MailTriage> recent = repository.findAllByOrderByReceivedAtDescPriorityDesc().stream()
                .filter(row -> row.getReceivedAt() != null && !row.getReceivedAt().isBefore(since))
                .toList();

        Map<Category, Long> byCategory = new EnumMap<>(Category.class);
        for (MailTriage row : recent) {
            if (row.getCategory() != null) {
                byCategory.merge(row.getCategory(), 1L, Long::sum);
            }
        }

        List<MailTriage> important = recent.stream()
                .filter(row -> row.getPriority() >= IMPORTANT_PRIORITY)
                .filter(row -> row.getCategory() != Category.OUTREACH_SPAM)
                .sorted(Comparator.comparingInt(MailTriage::getPriority).reversed()
                        .thenComparing(MailTriage::getReceivedAt, Comparator.reverseOrder()))
                .toList();

        List<MailTriage> waiting = recent.stream()
                .filter(MailTriage::isNeedsReply)
                .filter(row -> row.getCategory() != Category.OUTREACH_SPAM)
                .toList();

        List<MailTriage> otherWaiting = waiting.stream()
                .filter(row -> !important.contains(row))
                .toList();

        return new DigestDto(now, window, recent.size(), waiting.size(), byCategory,
                mapper.toDto(important), mapper.toDto(otherWaiting));
    }
}
