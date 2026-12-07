// Chat with the bot about the opened thread (with short memory) and "what do I have to do".
import { $, state } from "./state.js";
import { api } from "./api.js";
import { currentModel } from "./models.js";

const MAX_HISTORY_TURNS = 6;

function addChatMessage(text, cls, color) {
    const box = $("chatMessages");
    box.querySelector(".empty")?.remove();
    const div = document.createElement("div");
    div.className = "chat-message " + cls;
    if (color) div.style.color = color;
    div.textContent = text;
    box.append(div);
    box.scrollTop = box.scrollHeight;
    return div;
}

function remember(role, content) {
    state.chatHistory.push({ role, content });
    if (state.chatHistory.length > MAX_HISTORY_TURNS * 2) {
        state.chatHistory.splice(0, state.chatHistory.length - MAX_HISTORY_TURNS * 2);
    }
}

function setChatBusy(busy) {
    $("sendChatBtn").disabled = busy;
    $("actionsBtn").disabled = busy;
}

export function clearChat() {
    state.chatHistory = [];
    $("chatMessages").replaceChildren();
}

export async function sendChatQuestion() {
    const input = $("chatInput");
    const question = input.value.trim();
    if (!question) return;
    if (!state.currentThreadId) {
        addChatMessage("Спочатку оберіть лист зі списку.", "chat-message-bot", "var(--color-signal-orange)");
        return;
    }
    input.value = "";
    addChatMessage(question, "chat-message-user");
    const pending = addChatMessage("Думаю…", "chat-message-bot");
    setChatBusy(true);
    try {
        const response = await api("/threads/" + encodeURIComponent(state.currentThreadId) + "/chat", {
            method: "POST",
            body: JSON.stringify({
                message: question,
                model: currentModel(),
                history: state.chatHistory.slice(-MAX_HISTORY_TURNS)
            })
        });
        pending.textContent = response.answer;
        remember("user", question);
        remember("assistant", response.answer);
        if (response.missingInfo && response.missingInfo.length > 0) {
            addChatMessage("Потрібна додаткова інформація: " + response.missingInfo.join(", "),
                "chat-message-bot", "var(--color-signal-orange)");
        }
    } catch (error) {
        pending.textContent = "Помилка: " + error.message;
        pending.style.color = "var(--color-signal-orange)";
    } finally {
        setChatBusy(false);
        input.focus();
    }
}

function formatActions(items) {
    return items.map((item) => {
        const extra = [];
        if (item.deadline) extra.push("до " + item.deadline);
        if (item.amount) extra.push(item.amount);
        return "• " + item.task + (extra.length ? " — " + extra.join(", ") : "");
    }).join("\n");
}

export async function askActions() {
    if (!state.currentThreadId) {
        addChatMessage("Спочатку оберіть лист зі списку.", "chat-message-bot", "var(--color-signal-orange)");
        return;
    }
    const question = "Що від мене потрібно?";
    addChatMessage(question, "chat-message-user");
    const pending = addChatMessage("Шукаю завдання…", "chat-message-bot");
    setChatBusy(true);
    try {
        const response = await api("/threads/" + encodeURIComponent(state.currentThreadId) + "/actions", {
            method: "POST",
            body: JSON.stringify({ model: currentModel() })
        });
        const items = response.items || [];
        const text = items.length === 0
            ? "У цьому листі від вас нічого не потрібно."
            : "Що потрібно зробити:\n" + formatActions(items);
        pending.textContent = text;
        remember("user", question);
        remember("assistant", text);
    } catch (error) {
        pending.textContent = "Помилка: " + error.message;
        pending.style.color = "var(--color-signal-orange)";
    } finally {
        setChatBusy(false);
    }
}
