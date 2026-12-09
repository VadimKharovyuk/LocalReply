// Auth status and logout.
import { $, state } from "./state.js";
import { api } from "./api.js";
import { setBanner, updateAnalyzeControls, withBusy } from "./ui.js";
import { resetJobState } from "./jobs.js";
import { resetWorkspace } from "./inbox.js";
import { hideDigest } from "./digest.js";
import { updateWriteControls } from "./actions.js";

export function applyStatus(status) {
    state.authorized = Boolean(status.authorized);
    state.configured = Boolean(status.configured);
    state.canWrite = Boolean(status.canWrite);
    if (status.model) {
        state.defaultModel = status.model;
    }
    $("authBadge").textContent = state.authorized ? "Gmail підключено" : "Gmail не підключено";
    $("authBadge").className = "badge " + (state.authorized ? "ok" : "bad");
    $("logoutBtn").hidden = !state.authorized;
    $("authPanel").hidden = state.authorized;
    $("workspace").hidden = !state.authorized;
    if (!state.authorized) {
        resetJobState();
        $("authHint").textContent = state.configured
            ? "Файл client_secret.json знайдено. Потрібна авторизація Google."
            : "Файл credentials/client_secret.json не знайдено — дивіться README.";
    }
    updateAnalyzeControls();
    updateWriteControls();
}

export async function loadStatus() {
    try {
        const status = await api("/status");
        applyStatus(status);
        return status;
    } catch (error) {
        applyStatus({ authorized: false, configured: false });
        setBanner("Не вдалося зв’язатися із сервером: " + error.message);
        return null;
    }
}

/** Called by the API layer on HTTP 401. */
export function handleUnauthorized() {
    applyStatus({ authorized: false, configured: state.configured });
}

export async function logout() {
    if (state.busy) return;
    if (state.voiceInput) {
        state.voiceInput.stop();
    }
    await withBusy("Відключаю Gmail…", async () => {
        resetJobState();
        const status = await api("/auth/logout", { method: "POST" });
        resetWorkspace();
        hideDigest();
        applyStatus(status);
        setBanner("Gmail відключено. Тепер можна увійти з іншим акаунтом.", "success");
    });
}
