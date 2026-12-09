package dev.mailreply.service;

import dev.mailreply.mail.GoogleAuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Checks Gmail for new mail in the background (every {@code app.inbox.poll-interval},
 * one minute by default) and analyzes it, so the user does not have to press the button.
 *
 * <p>A quiet inbox costs one cheap {@code messages.list} call: threads whose newest message
 * is already cached are not fetched again. Only one run is active at a time (see
 * {@link AnalyzeJobService}); disable with {@code app.inbox.auto-analyze=false}.</p>
 */
@Component
@ConditionalOnProperty(name = "app.inbox.auto-analyze", havingValue = "true", matchIfMissing = true)
public class InboxPoller {

    private static final Logger log = LoggerFactory.getLogger(InboxPoller.class);

    private final GoogleAuthService auth;
    private final AnalyzeJobService jobs;

    public InboxPoller(GoogleAuthService auth, AnalyzeJobService jobs) {
        this.auth = auth;
        this.jobs = jobs;
    }

    @Scheduled(fixedDelayString = "${app.inbox.poll-interval:60s}",
            initialDelayString = "${app.inbox.poll-initial-delay:20s}")
    void poll() {
        try {
            if (auth.isAuthorized()) {
                jobs.startBackground();
            }
        } catch (RuntimeException e) {
            log.debug("Background inbox check skipped: {}", e.getMessage());
        }
    }
}
