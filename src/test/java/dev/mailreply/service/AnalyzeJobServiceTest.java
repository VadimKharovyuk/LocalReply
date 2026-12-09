package dev.mailreply.service;

import dev.mailreply.config.AppProperties;
import dev.mailreply.dto.AnalyzeJobDto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The background job must report progress, finish predictably and support cancellation.
 */
class AnalyzeJobServiceTest {

    private AnalyzeJobService service;

    @AfterEach
    void tearDown() {
        if (service != null) {
            service.shutdown();
        }
    }

    @Test
    void keepsAnalyzingBatchesUntilNothingIsLeft() {
        TriageService triage = mock(TriageService.class);
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        when(triage.analyzeNew(anyString(), any(AnalyzeProgress.class))).thenAnswer(invocation -> {
            AnalyzeProgress progress = invocation.getArgument(1);
            if (calls.incrementAndGet() == 1) {
                progress.onPlan(3, 2, 1);
                progress.onProgress(0, 2, 0, "first");
                progress.onProgress(1, 2, 1, "first");
                progress.onProgress(2, 2, 2, "second");
            } else {
                progress.onPlan(1, 1, 0);
                progress.onProgress(0, 1, 0, "third");
                progress.onProgress(1, 1, 1, "third");
            }
            return List.of();
        });

        service = new AnalyzeJobService(triage, properties());
        AnalyzeJobDto started = service.start(null);
        assertNotNull(started.id());
        assertEquals("test-model", started.model());

        AnalyzeJobDto finished = awaitFinished();
        assertEquals("DONE", finished.status());
        assertEquals(2, calls.get());
        assertEquals(3, finished.totalNew());
        assertEquals(3, finished.batchTotal());
        assertEquals(3, finished.processed());
        assertEquals(3, finished.analyzed());
        assertEquals(0, finished.remaining());
        assertNotNull(finished.finishedAt());
    }

    @Test
    void stopsWhenABatchMakesNoProgress() {
        TriageService triage = mock(TriageService.class);
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        when(triage.analyzeNew(anyString(), any(AnalyzeProgress.class))).thenAnswer(invocation -> {
            AnalyzeProgress progress = invocation.getArgument(1);
            calls.incrementAndGet();
            // Every thread fails in the model: nothing analyzed, still "remaining".
            progress.onPlan(2, 2, 2);
            progress.onProgress(2, 2, 0, "broken");
            return List.of();
        });

        service = new AnalyzeJobService(triage, properties());
        service.start(null);

        AnalyzeJobDto finished = awaitFinished();
        assertEquals("DONE", finished.status());
        assertEquals(1, calls.get());
        assertEquals(2, finished.remaining());
    }

    @Test
    void olderRunsStayAvailableAfterANewerOneStarts() {
        TriageService triage = mock(TriageService.class);
        when(triage.analyzeNew(anyString(), any(AnalyzeProgress.class))).thenAnswer(invocation -> {
            AnalyzeProgress progress = invocation.getArgument(1);
            progress.onPlan(0, 0, 0);
            return List.of();
        });

        service = new AnalyzeJobService(triage, properties());
        String first = service.start(null).id();
        awaitFinished();
        String second = service.startBackground().id();

        org.junit.jupiter.api.Assertions.assertNotEquals(first, second);
        assertEquals(first, service.get(first).id());
    }

    @Test
    void aLaterBatchFailureKeepsEarlierProgress() {
        TriageService triage = mock(TriageService.class);
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        when(triage.analyzeNew(anyString(), any(AnalyzeProgress.class))).thenAnswer(invocation -> {
            AnalyzeProgress progress = invocation.getArgument(1);
            if (calls.incrementAndGet() == 1) {
                progress.onPlan(4, 2, 2);
                progress.onProgress(2, 2, 2, "x");
                return List.of();
            }
            throw new dev.mailreply.exception.GmailException("Read timed out");
        });

        service = new AnalyzeJobService(triage, properties());
        service.start(null);

        AnalyzeJobDto finished = awaitFinished();
        assertEquals("DONE", finished.status());
        assertEquals(2, finished.analyzed());
        assertEquals(2, finished.remaining());
    }

    @Test
    void secondStartJoinsTheRunningJob() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        TriageService triage = mock(TriageService.class);
        when(triage.analyzeNew(anyString(), any(AnalyzeProgress.class))).thenAnswer(invocation -> {
            AnalyzeProgress progress = invocation.getArgument(1);
            progress.onPlan(1, 1, 0);
            release.await(2, TimeUnit.SECONDS);
            return List.of();
        });

        service = new AnalyzeJobService(triage, properties());
        AnalyzeJobDto first = service.start(null);
        AnalyzeJobDto second = service.start("other-model");
        assertEquals(first.id(), second.id());

        release.countDown();
        assertEquals("DONE", awaitFinished().status());
    }

    @Test
    void cancelStopsTheRun() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        TriageService triage = mock(TriageService.class);
        when(triage.analyzeNew(anyString(), any(AnalyzeProgress.class))).thenAnswer(invocation -> {
            AnalyzeProgress progress = invocation.getArgument(1);
            progress.onPlan(1, 1, 0);
            release.await(2, TimeUnit.SECONDS);
            return List.of();
        });

        service = new AnalyzeJobService(triage, properties());
        AnalyzeJobDto started = service.start(null);
        service.cancel(started.id());
        release.countDown();

        assertEquals("CANCELLED", awaitFinished().status());
    }

    @Test
    void unknownJobIsRejected() {
        service = new AnalyzeJobService(mock(TriageService.class), properties());
        assertThrows(IllegalArgumentException.class, () -> service.get("missing"));
    }

    private AnalyzeJobDto awaitFinished() {
        long deadline = System.currentTimeMillis() + 3000;
        AnalyzeJobDto latest;
        do {
            latest = service.latest();
            if (latest != null && !"RUNNING".equals(latest.status())) {
                return latest;
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        } while (System.currentTimeMillis() < deadline);
        throw new AssertionError("Analysis job did not finish in time: " + latest);
    }

    private static AppProperties properties() {
        return new AppProperties(
                new AppProperties.Google(Path.of("client.json"), Path.of("tokens")),
                new AppProperties.Ollama("http://localhost:11434", "test-model", false, 2048, Duration.ofSeconds(5)),
                new AppProperties.Inbox("in:inbox", 10, 1000, 3000, 5),
                new AppProperties.Prefilter(null, null));
    }
}
