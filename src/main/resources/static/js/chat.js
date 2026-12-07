// Chat with the bot about the opened thread.
import { $, state } from "./state.js";
import { api } from "./api.js";
import { currentModel } from "./models.js";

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

export function clearChat() {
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
    $("sendChatBtn").disabled = true;
    try {
        const response = await api("/threads/" + encodeURIComponent(state.currentThreadId) + "/chat", {
            method: "POST",
            body: JSON.stringify({ message: question, model: currentModel() })
        });
        pending.textContent = response.answer;
        if (response.missingInfo && response.missingInfo.length > 0) {
            addChatMessage("Потрібна додаткова інформація: " + response.missingInfo.join(", "),
                "chat-message-bot", "var(--color-signal-orange)");
        }
    } catch (error) {
        pending.textContent = "Помилка: " + error.message;
        pending.style.color = "var(--color-signal-orange)";
    } finally {
        $("sendChatBtn").disabled = false;
        input.focus();
    }
}
