// Reply draft generation.
import { $, state } from "./state.js";
import { api } from "./api.js";
import { setBanner, withBusy } from "./ui.js";
import { currentModel } from "./models.js";

export function renderMissing(items) {
    const box = $("missing");
    box.replaceChildren();
    if (!items || items.length === 0) {
        box.hidden = true;
        return;
    }
    const title = document.createElement("strong");
    title.textContent = "Уточніть перед надсиланням:";
    const list = document.createElement("ul");
    for (const item of items) {
        const li = document.createElement("li");
        li.textContent = item;
        list.append(li);
    }
    box.append(title, list);
    box.hidden = false;
}

export async function generateReply() {
    if (state.busy) return;
    if (state.voiceInput) {
        state.voiceInput.stop();
    }
    if (!state.currentThreadId) {
        setBanner("Спочатку виберіть лист у списку.");
        return;
    }
    const notes = $("notes").value.trim();
    if (!notes) {
        setBanner("Опишіть, що потрібно відповісти.");
        $("notes").focus();
        return;
    }

    await withBusy("Складаю чернетку…", async () => {
        const result = await api("/threads/" + encodeURIComponent(state.currentThreadId) + "/reply", {
            method: "POST",
            body: JSON.stringify({
                notes: notes,
                tone: $("tone").value,
                language: $("language").value.trim() || null,
                model: currentModel()
            })
        });
        $("draft").value = result.draft || "";
        renderMissing(result.missingInfo || []);
        setBanner("");
    });
}

export async function copyDraft() {
    const draft = $("draft").value;
    if (!draft) return;
    try {
        await navigator.clipboard.writeText(draft);
    } catch (_) {
        $("draft").select();
        document.execCommand("copy");
    }
    setBanner("Чернетку скопійовано.", "success");
}
