// Ollama model list and selection.
import { $, state } from "./state.js";
import { api } from "./api.js";
import { setBanner } from "./ui.js";
import { formatBytes } from "./utils.js";

export async function loadModels(fallbackModel) {
    const select = $("modelSelect");
    select.disabled = true;
    select.replaceChildren(new Option("Завантажую…", ""));
    try {
        const data = await api("/models");
        const models = (data.models || []).slice().sort((a, b) => a.name.localeCompare(b.name));
        state.models = models;
        state.defaultModel = data.defaultModel || fallbackModel || state.defaultModel || "";

        let saved = null;
        try { saved = localStorage.getItem("localreply.model"); } catch (_) { /* private mode */ }

        const available = new Set(models.map((model) => model.name));
        const selected = [saved, state.defaultModel, models.length ? models[0].name : null]
            .find((name) => name && available.has(name)) || "";
        state.selectedModel = selected;

        select.replaceChildren();
        if (models.length === 0) {
            const fallback = state.defaultModel || "—";
            select.append(new Option(fallback + " (не знайдено)", fallback));
            select.disabled = false;
            return;
        }

        for (const model of models) {
            const details = [model.parameterSize, formatBytes(model.sizeBytes)]
                .filter(Boolean)
                .join(" · ");
            const suffix = model.name === state.defaultModel ? " (за замовчуванням)" : "";
            select.append(new Option(
                model.name + (details ? " · " + details : "") + suffix,
                model.name,
                false,
                model.name === selected));
        }
        select.disabled = false;
    } catch (error) {
        const fallback = fallbackModel || state.defaultModel || "gemma3:4b";
        state.defaultModel = state.defaultModel || fallback;
        select.replaceChildren(new Option(fallback + " (Ollama недоступна)", fallback));
        select.disabled = false;
        setBanner("Не вдалося отримати список моделей Ollama: " + error.message);
    }
}

export function currentModel() {
    const select = $("modelSelect");
    return select && select.value ? select.value : (state.selectedModel || state.defaultModel || null);
}

export function rememberSelectedModel() {
    state.selectedModel = $("modelSelect").value;
    try {
        localStorage.setItem("localreply.model", state.selectedModel);
    } catch (_) { /* private mode */ }
}
