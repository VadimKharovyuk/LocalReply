package dev.mailreply.service;

/**
 * Receives progress from an inbox analysis run.
 *
 * <p>All methods are called from the single analysis worker thread, one thread at a
 * time, so implementations do not need to synchronize their own counters.</p>
 */
public interface AnalyzeProgress {

    /**
     * No-op implementation for synchronous calls that do not need progress.
     */
    AnalyzeProgress NONE = new AnalyzeProgress() {
    };

    /**
     * Called once before the batch starts.
     *
     * @param totalNew   all new threads found in Gmail
     * @param batchTotal threads this run will actually analyze
     * @param remaining  new threads left for the next run
     */
    default void onPlan(int totalNew, int batchTotal, int remaining) {
    }

    /**
     * Called before and after every thread.
     *
     * @param processed threads attempted so far
     * @param batchTotal threads in this run
     * @param analyzed  threads successfully saved to the cache
     * @param current   subject (or sender) currently being analyzed, may be {@code null}
     */
    default void onProgress(int processed, int batchTotal, int analyzed, String current) {
    }

    /**
     * Polled between threads. Work already saved stays cached when cancelled.
     */
    default boolean isCancelled() {
        return false;
    }
}
