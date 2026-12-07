package dev.mailreply.service;

import dev.mailreply.config.AppProperties;
import dev.mailreply.dto.AnalyzeJobDto;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Runs inbox analysis in the background so the UI can show threads as they appear.
 *
 * <p>There is exactly one worker: Ollama handles one generation at a time on a typical
 * laptop, and parallel requests would multiply the KV cache and RAM usage. Starting a
 * second run while one is active returns the active run instead of queueing work.</p>
 */
@Service
public class AnalyzeJobService {

    private static final Logger log = LoggerFactory.getLogger(AnalyzeJobService.class);

    private final TriageService triage;
    private final AppProperties props;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "inbox-analyze");
        thread.setDaemon(true);
        return thread;
    });

    private final Object lock = new Object();
    private volatile Job current;

    public AnalyzeJobService(TriageService triage, AppProperties props) {
        this.triage = triage;
        this.props = props;
    }

    /**
     * Starts a run, or returns the one that is already running.
     */
    public AnalyzeJobDto start(String requestedModel) {
        synchronized (lock) {
            Job active = current;
            if (active != null && active.isRunning()) {
                return active.snapshot();
            }
            Job job = new Job(UUID.randomUUID().toString(), resolveModel(requestedModel));
            current = job;
            worker.submit(() -> run(job));
            log.info("Started inbox analysis job {} with model {}", job.id, job.model);
            return job.snapshot();
        }
    }

    /**
     * Latest run (running or finished), or {@code null} before the first one.
     */
    public AnalyzeJobDto latest() {
        Job job = current;
        return job == null ? null : job.snapshot();
    }

    public AnalyzeJobDto get(String id) {
        Job job = requireJob(id);
        return job.snapshot();
    }

    public AnalyzeJobDto cancel(String id) {
        Job job = requireJob(id);
        job.cancel();
        return job.snapshot();
    }

    /**
     * Cancels the active run, for example when the user logs out of Gmail.
     */
    public void cancelCurrent() {
        Job job = current;
        if (job != null) {
            job.cancel();
        }
    }

    @PreDestroy
    void shutdown() {
        cancelCurrent();
        worker.shutdownNow();
    }

    private Job requireJob(String id) {
        Job job = current;
        if (job == null || !job.id.equals(id)) {
            throw new IllegalArgumentException("Unknown analysis job: " + id);
        }
        return job;
    }

    private void run(Job job) {
        try {
            triage.analyzeNew(job.model, job);
            job.finish(job.isCancelled() ? Status.CANCELLED : Status.DONE, null);
        } catch (Exception e) {
            log.warn("Inbox analysis job {} failed: {}", job.id, e.getMessage());
            job.finish(Status.FAILED, e.getMessage());
        }
    }

    private String resolveModel(String requested) {
        return requested == null || requested.isBlank()
                ? props.ollama().model()
                : requested.strip();
    }

    private enum Status {
        RUNNING, DONE, CANCELLED, FAILED
    }

    /**
     * Mutable run state. Written by the worker and read by HTTP threads, so every
     * access goes through {@code synchronized} (except the cancellation flag).
     */
    private static final class Job implements AnalyzeProgress {

        private final String id;
        private final String model;
        private final Instant startedAt = Instant.now();

        private Status status = Status.RUNNING;
        private int totalNew;
        private int batchTotal;
        private int processed;
        private int analyzed;
        private int remaining;
        private String currentSubject;
        private String error;
        private Instant finishedAt;
        private volatile boolean cancelled;

        private Job(String id, String model) {
            this.id = id;
            this.model = model;
        }

        @Override
        public synchronized void onPlan(int totalNew, int batchTotal, int remaining) {
            this.totalNew = totalNew;
            this.batchTotal = batchTotal;
            this.remaining = remaining;
        }

        @Override
        public synchronized void onProgress(int processed, int batchTotal, int analyzed, String current) {
            this.processed = processed;
            this.batchTotal = batchTotal;
            this.analyzed = analyzed;
            this.currentSubject = current;
        }

        @Override
        public boolean isCancelled() {
            return cancelled;
        }

        private boolean isRunning() {
            return status == Status.RUNNING;
        }

        private synchronized void cancel() {
            cancelled = true;
        }

        private synchronized void finish(Status status, String error) {
            this.status = status;
            this.error = error;
            this.currentSubject = null;
            this.finishedAt = Instant.now();
        }

        private synchronized AnalyzeJobDto snapshot() {
            return new AnalyzeJobDto(
                    id,
                    status.name(),
                    model,
                    totalNew,
                    batchTotal,
                    processed,
                    analyzed,
                    remaining,
                    currentSubject,
                    error,
                    startedAt,
                    finishedAt);
        }
    }
}
