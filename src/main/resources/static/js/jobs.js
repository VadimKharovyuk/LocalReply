// Background inbox analysis: start, poll, cancel, resume.
import { $, state } from "./state.js";
import { api } from "./api.js";
import { setBanner, updateAnalyzeControls } from "./ui.js";
import { currentModel } from "./models.js";
import { loadInbox } from "./inbox.js";

export function stopJobPolling() {
    if (state.jobTimer) {
        clearTimeout(state.jobTimer);
        state.jobTimer = null;
    }
}

/** Stops polling and clears every "analysis in progress" flag. */
export function resetJobState() {
    stopJobPolling();
    state.analyzing = false;
    state.cancelling = false;
    state.jobId = null;
    $("analyzeProgress").hidden = true;
}

function renderJob(job) {
    const box = $("analyzeProgress");
    if (!job || job.status !== "RUNNING") {
        box.hidden = true;
        return;
    }
    box.hidden = false;

    const total = job.batchTotal || 0;
    const processed = job.processed || 0;
    $("analyzeBar").style.width = total > 0
        ? Math.min(100, Math.round((processed / total) * 100)) + "%"
        : "8%";
    $("analyzeText").textContent = total > 0
        ? "Аналізую " + processed + " з " + total
        : "Готую список листів…";

    const parts = [];
    if (job.totalNew > 0) {
        parts.push("нових: " + job.totalNew);
    }
    if (job.batchTotal > 0) {
        parts.push("готово: " + job.analyzed);
    }
    if (job.remaining > 0) {
        parts.push("у наступний раз: " + job.remaining);
    }
    $("analyzeCount").textContent = parts.join(" · ");

    $("analyzeCurrent").hidden = !job.current;
    $("analyzeCurrent").textContent = job.current ? "Зараз: " + job.current : "";
    updateAnalyzeControls();
}

function finishJob(job) {
    resetJobState();
    updateAnalyzeControls();

    if (job.status === "DONE") {
        if (job.totalNew === 0) {
            setBanner("Нових листів для аналізу немає.", "success");
            return;
        }
        let message = "Проаналізовано " + job.analyzed + " з " + job.batchTotal
            + " тредів (" + job.model + ").";
        if (job.remaining > 0) {
            message += " Залишилось " + job.remaining
                + " — натисніть «Проаналізувати нові» ще раз.";
        }
        setBanner(message, "success");
    } else if (job.status === "CANCELLED") {
        setBanner("Аналіз скасовано. Уже оброблені листи збережено.", "success");
    } else {
        setBanner("Не вдалося завершити аналіз: " + (job.error || "невідома помилка"));
    }
}

async function pollJob(jobId) {
    if (state.jobId !== jobId) return;
    try {
        const job = await api("/inbox/analyze/" + encodeURIComponent(jobId));
        if (state.jobId !== jobId) return;
        await loadInbox();
        renderJob(job);
        if (job.status === "RUNNING") {
            state.jobTimer = setTimeout(() => pollJob(jobId), 1500);
        } else {
            finishJob(job);
        }
    } catch (error) {
        resetJobState();
        updateAnalyzeControls();
        setBanner(error.message || "Не вдалося отримати стан аналізу.");
    }
}

export async function analyze() {
    if (state.busy || state.analyzing) return;
    state.analyzing = true;
    state.cancelling = false;
    state.jobId = null;
    setBanner("");
    renderJob({ status: "RUNNING", batchTotal: 0, totalNew: 0, processed: 0, analyzed: 0, remaining: 0 });
    try {
        const job = await api("/inbox/analyze", {
            method: "POST",
            body: JSON.stringify({ model: currentModel() })
        });
        state.jobId = job.id;
        await loadInbox();
        renderJob(job);
        if (job.status === "RUNNING") {
            state.jobTimer = setTimeout(() => pollJob(job.id), 1200);
        } else {
            finishJob(job);
        }
    } catch (error) {
        resetJobState();
        updateAnalyzeControls();
        setBanner(error.message);
    }
}

export async function cancelAnalyze() {
    if (!state.analyzing || state.cancelling || !state.jobId) return;
    state.cancelling = true;
    updateAnalyzeControls();
    $("analyzeText").textContent = "Скасовую після поточного листа…";
    try {
        await api("/inbox/analyze/" + encodeURIComponent(state.jobId) + "/cancel", {
            method: "POST"
        });
    } catch (error) {
        state.cancelling = false;
        updateAnalyzeControls();
        setBanner(error.message);
    }
}

export async function restoreJob() {
    try {
        const job = await api("/inbox/analyze");
        if (job && job.status === "RUNNING") {
            state.analyzing = true;
            state.cancelling = false;
            state.jobId = job.id;
            renderJob(job);
            state.jobTimer = setTimeout(() => pollJob(job.id), 600);
        }
    } catch (_) {
        // Resuming is best-effort; the main UI keeps working.
    }
}
