// Generic UI helpers: banner, activity label, "busy" lock, analyze buttons.
import { $, state } from "./state.js";

export function setBanner(message, kind = "error") {
    const banner = $("banner");
    if (!message) {
        banner.hidden = true;
        banner.textContent = "";
        return;
    }
    banner.hidden = false;
    banner.className = "banner " + kind;
    banner.textContent = message;
}

export function setActivity(message) {
    $("activity").textContent = message || "";
}

export function updateAnalyzeControls() {
    $("analyzeBtn").disabled = state.busy || state.analyzing;
    $("cancelAnalyzeBtn").disabled = !state.analyzing || state.cancelling;
    $("generateBtn").disabled = state.busy || state.analyzing;
}

export async function withBusy(label, action) {
    state.busy = true;
    setBanner("");
    setActivity(label);
    const disabledBefore = new Set();
    document.querySelectorAll("button, textarea, select, input").forEach((element) => {
        if (element.disabled) {
            disabledBefore.add(element);
        } else {
            element.disabled = true;
        }
    });
    try {
        await action();
    } catch (error) {
        setBanner(error.message || "Невідома помилка");
    } finally {
        state.busy = false;
        setActivity("");
        document.querySelectorAll("button, textarea, select, input").forEach((element) => {
            if (!disabledBefore.has(element)) {
                element.disabled = false;
            }
        });
        updateAnalyzeControls();
    }
}
