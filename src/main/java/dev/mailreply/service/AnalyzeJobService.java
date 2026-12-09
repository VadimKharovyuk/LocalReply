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

    /** Safety cap: batches per run (20 threads each by default). */
    private static final int MAX_ROUNDS = 25;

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
    /** Recent runs by id, so a UI polling an older run still finds it after a newer one started. */
    private final java.util.Map<String, Job> recent = new java.util.LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<String, Job> eldest) {
            return size() > 10;
        }
    };
    /** Model of the last run the user started; the background poller reuses it. */
    private volatile String preferredModel;

    public AnalyzeJobService(TriageService triage, AppProperties props) {
        this.triage = triage;
        this.props = props;
    }

    /**
     * Starts a run, or returns the one that is already running.
     */
    public AnalyzeJobDto start(String requestedModel) {
        return start(requestedModel, false);
    }

    /**
     * Run started by the scheduler: uses the model of the last manual run and logs quietly.
     * Does nothing when a run is already active.
     */
    public AnalyzeJobDto startBackground() {
        return start(preferredModel, true);
    }

    private AnalyzeJobDto start(String requestedModel, boolean background) {
        synchronized (lock) {
            Job active = current;
            if (active != null && active.isRunning()) {
                return active.snapshot();
            }
            if (!background && requestedModel != null && !requestedModel.isBlank()) {
                preferredModel = requestedModel.strip();
            }
            Job job = new Job(UUID.randomUUID().toString(), resolveModel(requestedModel));
            current = job;
            recent.put(job.id, job);
            worker.submit(() -> run(job));
            if (background) {
                log.debug("Started background inbox check {} with model {}", job.id, job.model);
            } else {
                log.info("Started inbox analysis job {} with model {}", job.id, job.model);
            }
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
        Job job;
        synchronized (lock) {
            job = recent.get(id);
        }
        if (job == null) {
            throw new IllegalArgumentException("Unknown analysis job: " + id);
        }
        return job;
    }

    private void run(Job job) {
        try {
            // analyzeNew handles one batch; keep going until everything new is analyzed,
            // so the user does not have to press the button several times.
            for (int round = 0; round < MAX_ROUNDS && !job.isCancelled(); round++) {
                int analyzedBefore = job.analyzed;
                try {
                    triage.analyzeNew(job.model, job);
                } catch (RuntimeException e) {
                    if (round > 0 && job.analyzed > 0) {
                        // A later batch could not reach Gmail (for example a timeout): keep what
                        // is already saved and let the next scheduled check continue.
                        log.warn("Inbox analysis job {} stopped early: {}", job.id, e.getMessage());
                        break;
                    }
                    throw e;
                }
                boolean progressed = job.analyzed > analyzedBefore;
                if (job.remaining == 0 || !progressed) {
                    break;
                }
                job.nextRound();
            }
            if (!job.isCancelled()) {
                triage.prefetchTop(props.inbox().prefetchCount(), job::isCancelled);
            }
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
        // Totals of the rounds that already finished, so progress is cumulative per run.
        private int carriedProcessed;
        private int carriedAnalyzed;

        private Job(String id, String model) {
            this.id = id;
            this.model = model;
        }

        @Override
        public synchronized void onPlan(int totalNew, int batchTotal, int remaining) {
            this.totalNew = carriedProcessed + totalNew;
            this.batchTotal = carriedProcessed + totalNew; // whole run, not just this batch
            this.remaining = remaining;
        }

        /** Called between batches: remembers what is done and keeps the bar going. */
        private synchronized void nextRound() {
            carriedProcessed = processed;
            carriedAnalyzed = analyzed;
        }

        @Override
        public synchronized void onProgress(int processed, int batchTotal, int analyzed, String current) {
            this.processed = carriedProcessed + processed;
            this.analyzed = carriedAnalyzed + analyzed;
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
