// Inbox list, filtering, opening a thread, resetting the workspace.
import { $, state, CATEGORY_LABELS } from "./state.js";
import { api } from "./api.js";
import { withBusy } from "./ui.js";
import { formatDate } from "./utils.js";
import { renderThread } from "./thread.js";
import { renderMissing } from "./reply.js";
import { clearChat } from "./chat.js";
import { matches, parseQuery } from "./search.js";
import { hideUndo, updateWriteControls } from "./actions.js";

export async function loadInbox() {
    const items = await api("/inbox");
    state.items = items || [];
    renderInbox();
}

function createMailItem(item) {
    const button = document.createElement("button");
    button.type = "button";
    button.dataset.threadId = item.threadId;
    button.addEventListener("click", () => openThread(item.threadId));

    const top = document.createElement("div");
    top.className = "mail-top";

    const priority = document.createElement("span");
    priority.className = "priority p" + item.priority;
    priority.textContent = "P" + item.priority;

    const category = document.createElement("span");
    category.className = "cat";
    category.textContent = CATEGORY_LABELS[item.category] || item.category || "—";

    const date = document.createElement("span");
    date.className = "date";
    date.textContent = formatDate(item.receivedAt);

    top.append(priority, category, date);

    const from = document.createElement("div");
    from.className = "mail-from";
    from.textContent = item.fromName || item.fromEmail || "(невідомий відправник)";

    const subject = document.createElement("div");
    subject.className = "mail-subject";
    subject.textContent = item.subject || "(без теми)";

    const summary = document.createElement("div");
    summary.className = "mail-summary";
    summary.textContent = item.summary || "";

    button.append(top, from, subject, summary);
    return button;
}

function showListMessage(list, text) {
    list.replaceChildren();
    const empty = document.createElement("div");
    empty.className = "empty";
    empty.textContent = text;
    list.append(empty);
}

export function renderInbox() {
    const list = $("mailList");
    const tokens = parseQuery(state.query);
    const visible = state.items.filter((item) =>
        (state.filter === "ALL" || item.category === state.filter) && matches(item, tokens));
    const fresh = visible.filter((item) => item.unread).length;
    $("filterCount").textContent = visible.length + " із " + state.items.length
        + (fresh > 0 ? " · нових: " + fresh : "");

    if (state.items.length === 0) {
        showListMessage(list, "Кеш порожній. Натисніть «Проаналізувати нові» — локальна модель може думати кілька хвилин.");
        return;
    }
    if (visible.length === 0) {
        showListMessage(list, state.query.trim()
            ? "Нічого не знайдено за запитом «" + state.query.trim() + "»."
            : "У цій категорії листів немає.");
        return;
    }

    // Keep existing nodes and only insert new ones: polling every 1.5 s must not
    // rebuild the list, reset its scroll or steal focus while the user is reading.
    const existing = new Map();
    for (const node of Array.from(list.children)) {
        if (node.dataset && node.dataset.threadId) {
            existing.set(node.dataset.threadId, node);
        } else {
            node.remove();
        }
    }

    const seen = new Set();
    for (const item of visible) {
        seen.add(item.threadId);
        const button = existing.get(item.threadId) || createMailItem(item);
        button.className = "mail-item"
            + (item.unread ? " unread" : " read")
            + (item.threadId === state.currentThreadId ? " selected" : "");
        list.append(button);
    }
    for (const [threadId, node] of existing) {
        if (!seen.has(threadId)) {
            node.remove();
        }
    }
}

export async function openThread(threadId) {
    if (state.busy || !threadId) return;
    if (state.voiceInput) {
        state.voiceInput.stop();
    }
    await withBusy("Завантажую переписку…", async () => {
        const thread = await api("/threads/" + encodeURIComponent(threadId));
        state.currentThreadId = threadId;
        clearChat();
        renderThread(thread);
        const item = state.items.find((candidate) => candidate.threadId === threadId);
        if (item && item.unread) {
            item.unread = false;
            // Local mark only: Gmail's own read state is not changed.
            api("/threads/" + encodeURIComponent(threadId) + "/seen", { method: "POST" }).catch(() => {});
        }
        renderInbox();
        updateWriteControls();
    });
}

/** Clears the opened thread, the draft and the chat (after Trash or logout). */
export function resetThreadView() {
    state.currentThreadId = null;
    $("threadSubject").textContent = "Оберіть лист";
    $("threadCount").textContent = "";
    const empty = document.createElement("div");
    empty.className = "empty";
    empty.textContent = "Виберіть лист зі списку ліворуч.";
    $("messages").replaceChildren(empty);
    clearChat();
    $("notes").value = "";
    $("draft").value = "";
    renderMissing([]);
    updateWriteControls();
}

export function resetWorkspace() {
    hideUndo();
    state.items = [];
    state.currentThreadId = null;
    state.filter = "ALL";
    state.query = "";
    $("searchInput").value = "";
    $("searchClear").hidden = true;
    $("categoryFilter").value = "ALL";
    renderInbox();

    $("threadSubject").textContent = "Оберіть лист";
    $("threadCount").textContent = "";
    const empty = document.createElement("div");
    empty.className = "empty";
    empty.textContent = "Виберіть лист зі списку ліворуч.";
    $("messages").replaceChildren(empty);

    clearChat();
    $("notes").value = "";
    $("draft").value = "";
    renderMissing([]);
}
