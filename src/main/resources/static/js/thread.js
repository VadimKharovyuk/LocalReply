// Rendering of the opened thread.
import { $ } from "./state.js";
import { formatDate } from "./utils.js";

export function renderThread(thread) {
    $("threadSubject").textContent = thread.subject || "(без теми)";
    $("threadCount").textContent = (thread.messages ? thread.messages.length : 0) + " повідом.";
    const container = $("messages");
    container.replaceChildren();

    if (!thread.messages || thread.messages.length === 0) {
        const empty = document.createElement("div");
        empty.className = "empty";
        empty.textContent = "У цьому треді немає повідомлень.";
        container.append(empty);
        return;
    }

    for (const message of thread.messages) {
        const article = document.createElement("article");
        article.className = "message";

        const meta = document.createElement("div");
        meta.className = "message-meta";

        const name = document.createElement("span");
        name.className = "name";
        name.textContent = message.fromMe ? "Я" : (message.fromName || message.fromEmail || "(невідомий)");

        const address = document.createElement("span");
        address.textContent = message.fromEmail || "";

        const date = document.createElement("span");
        date.textContent = formatDate(message.date);

        meta.append(name, address, date);

        const pre = document.createElement("pre");
        pre.textContent = message.text || "";

        article.append(meta, pre);
        container.append(article);
    }
    container.scrollTop = 0;
}
