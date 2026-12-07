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
    $("generateBtn").addEventListener("click", generateReply);
    $("copyBtn").addEventListener("click", copyDraft);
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
}

init();
