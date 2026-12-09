package dev.mailreply.service;

import dev.mailreply.mail.GoogleAuthService;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InboxPollerTest {

    @Test
    void startsABackgroundRunOnlyWhenGmailIsConnected() {
        GoogleAuthService auth = mock(GoogleAuthService.class);
        AnalyzeJobService jobs = mock(AnalyzeJobService.class);
        InboxPoller poller = new InboxPoller(auth, jobs);

        when(auth.isAuthorized()).thenReturn(false);
        poller.poll();
        verify(jobs, never()).startBackground();

        when(auth.isAuthorized()).thenReturn(true);
        poller.poll();
        verify(jobs).startBackground();
    }

    @Test
    void aFailingCheckDoesNotStopTheSchedule() {
        GoogleAuthService auth = mock(GoogleAuthService.class);
        AnalyzeJobService jobs = mock(AnalyzeJobService.class);
        when(auth.isAuthorized()).thenThrow(new IllegalStateException("boom"));

        new InboxPoller(auth, jobs).poll();
    }
}
