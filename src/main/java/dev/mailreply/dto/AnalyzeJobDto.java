package dev.mailreply.dto;

import java.time.Instant;

/**
 * State of one background inbox analysis run, polled by the UI.
 *
 * <p>{@code totalNew} is how many new threads Gmail returned, {@code batchTotal} is how
 * many of them this run handles (bounded by {@code app.inbox.analyze-batch-size}), and
 * {@code remaining} is what is left for the next run.</p>
 *
 * @param status    {@code RUNNING}, {@code DONE}, {@code CANCELLED} or {@code FAILED}
 * @param current   subject (or sender) currently being analyzed, may be {@code null}
 * @param error     failure message when {@code status} is {@code FAILED}
 * @param startedAt when the run was accepted
 * @param finishedAt when it stopped, {@code null} while running
 */
public record AnalyzeJobDto(
        String id,
        String status,
        String model,
        int totalNew,
        int batchTotal,
        int processed,
        int analyzed,
        int remaining,
        String current,
        String error,
        Instant startedAt,
        Instant finishedAt) {
}
