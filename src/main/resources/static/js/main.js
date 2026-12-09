// Entry point: wires the DOM to the feature modules.
import { $, state } from "./state.js";
import { setUnauthorizedHandler } from "./api.js";
import { setBanner, withBusy } from "./ui.js";
import { createVoiceInput } from "./voice-input.js";
import { handleUnauthorized, loadStatus, logout } from "./status.js";
import { loadModels, rememberSelectedModel } from "./models.js";
import { loadInbox, renderInbox } from "./inbox.js";
import { analyze, cancelAnalyze, restoreJob } from "./jobs.js";
import { copyDraft, generateReply } from "./reply.js";
import { askActions, sendChatQuestion } from "./chat.js";
import { hideDigest, showDigest } from "./digest.js";
import { cancelSend, confirmSend, openSendDialog, trashCurrent } from "./actions.js";

/** Reply / Bot tabs on the right side. */
function initTabs() {
    const tabs = document.querySelectorAll(".tabs .tab");
    const show = (name) => {
        tabs.forEach((tab) => {
            const active = tab.dataset.tab === name;
            tab.classList.toggle("selected", active);
            tab.setAttribute("aria-selected", String(active));
            tab.tabIndex = active ? 0 : -1;
            $(tab.getAttribute("aria-controls")).hidden = !active;
        });
    };
    tabs.forEach((tab, index) => {
        tab.addEventListener("click", () => show(tab.dataset.tab));
        tab.addEventListener("keydown", (event) => {
            if (event.key !== "ArrowRight" && event.key !== "ArrowLeft") return;
            const next = tabs[(index + (event.key === "ArrowRight" ? 1 : tabs.length - 1)) % tabs.length];
            show(next.dataset.tab);
            next.focus();
        });
    });
}

/**
 * The server checks Gmail in the background (see InboxPoller). Here the list is refreshed
 * from the cache every 30 s, and a running background analysis shows its progress.
 */
function startAutoRefresh() {
    const tick = async () => {
        if (!state.authorized || state.busy || document.hidden) return;
        try {
            if (!state.analyzing) {
                await restoreJob();
            }
            await loadInbox();
        } catch (_) {
            // Best effort: the next tick tries again.
        }
    };
    setInterval(tick, 30000);
    document.addEventListener("visibilitychange", () => {
        if (!document.hidden) tick();
    });
}

async function init() {
    setUnauthorizedHandler(handleUnauthorized);

    const params = new URLSearchParams(window.location.search);
    if (params.get("error")) {
        setBanner(params.get("error"));
    } else if (params.get("authorized")) {
        setBanner("Gmail успішно підключено.", "success");
    }
    if (params.has("error") || params.has("authorized")) {
        window.history.replaceState({}, "", "/app");
    }

    $("refreshBtn").addEventListener("click", () => {
        if (!state.busy) {
            withBusy("Оновлюю список…", loadInbox);
        }
    });
    $("analyzeBtn").addEventListener("click", analyze);
    $("cancelAnalyzeBtn").addEventListener("click", cancelAnalyze);
    $("categoryFilter").addEventListener("change", () => {
        state.filter = $("categoryFilter").value;
        renderInbox();
    });
    const search = $("searchInput");
    const applySearch = () => {
        state.query = search.value;
        $("searchClear").hidden = !search.value;
        renderInbox();
    };
    search.addEventListener("input", applySearch);
    search.addEventListener("keydown", (event) => {
        if (event.key === "Escape" && search.value) {
            search.value = "";
            applySearch();
        }
    });
    $("searchClear").addEventListener("click", () => {
        search.value = "";
        applySearch();
        search.focus();
    });
    $("generateBtn").addEventListener("click", generateReply);
    $("copyBtn").addEventListener("click", copyDraft);
    $("sendBtn").addEventListener("click", openSendDialog);
    $("sendConfirm").addEventListener("click", confirmSend);
    $("sendCancel").addEventListener("click", cancelSend);
    $("trashBtn").addEventListener("click", trashCurrent);
    $("logoutBtn").addEventListener("click", logout);
    $("chatForm").addEventListener("submit", (event) => {
        event.preventDefault();
        sendChatQuestion();
    });
    $("actionsBtn").addEventListener("click", askActions);
    $("digestBtn").addEventListener("click", showDigest);
    $("digestHours").addEventListener("change", showDigest);
    $("digestClose").addEventListener("click", hideDigest);
    $("modelSelect").addEventListener("change", rememberSelectedModel);
    initTabs();

    state.voiceInput = createVoiceInput({
        textarea: $("notes"),
        button: $("voiceBtn"),
        languageSelect: $("voiceLang"),
        status: $("voiceStatus")
    });

    $("notes").addEventListener("keydown", (event) => {
        if ((event.ctrlKey || event.metaKey) && event.key === "Enter") {
            event.preventDefault();
            generateReply();
        }
    });

    const status = await loadStatus();
    await loadModels(status && status.model);
    if (status && status.authorized) {
        await withBusy("Завантажую кеш…", loadInbox);
        await restoreJob();
    }
    startAutoRefresh();
}

init();
