// Write actions (only when the server runs with app.google.write-enabled=true):
// send the draft after an explicit confirmation, move a thread to Trash (with undo).
import { $, state } from "./state.js";
import { api } from "./api.js";
import { setBanner, withBusy } from "./ui.js";
import { loadInbox, renderInbox, resetThreadView } from "./inbox.js";
import { analyze } from "./jobs.js";

let pendingTarget = null;
let undoTimer = null;

/** Shows or hides the write buttons for the current status / opened thread. */
export function updateWriteControls() {
    const enabled = state.canWrite;
    $("sendBtn").hidden = !enabled;
    $("trashBtn").hidden = !enabled || !state.currentThreadId;
}

function threadPath(suffix) {
    return "/threads/" + encodeURIComponent(state.currentThreadId) + suffix;
}

export async function openSendDialog() {
    if (state.busy || !state.canWrite) return;
    if (!state.currentThreadId) {
        setBanner("Спочатку виберіть лист у списку.");
        return;
    }
    const draft = $("draft").value.trim();
    if (!draft) {
        setBanner("Чернетка порожня: спочатку складіть або напишіть відповідь.");
        return;
    }
    await withBusy("Готую надсилання…", async () => {
        pendingTarget = await api(threadPath("/reply-target"));
        $("sendTo").textContent = pendingTarget.to;
        $("sendSubject").textContent = pendingTarget.subject;
        $("sendBody").value = draft;
        $("sendDialog").showModal();
    });
}

export async function confirmSend() {
    if (!pendingTarget) return;
    const body = $("sendBody").value.trim();
    if (!body) {
        $("sendBody").focus();
        return;
    }
    const target = pendingTarget;
    $("sendDialog").close();
    pendingTarget = null;
    await withBusy("Надсилаю…", async () => {
        const result = await api(threadPath("/send"), {
            method: "POST",
            body: JSON.stringify({ body: body, to: target.to, confirm: true })
        });
        $("draft").value = "";
        $("notes").value = "";
        setBanner("Відповідь надіслано: " + result.to, "success");
    });
}

export function cancelSend() {
    pendingTarget = null;
    $("sendDialog").close();
}

export async function trashCurrent() {
    if (state.busy || !state.canWrite || !state.currentThreadId) return;
    const subject = $("threadSubject").textContent;
    if (!window.confirm("Перенести лист «" + subject + "» у кошик Gmail?\nЙого можна повернути з кошика протягом 30 днів.")) {
        return;
    }
    const threadId = state.currentThreadId;
    await withBusy("Переношу в кошик…", async () => {
        await api("/threads/" + encodeURIComponent(threadId) + "/trash", { method: "POST" });
        state.items = state.items.filter((item) => item.threadId !== threadId);
        resetThreadView();
        renderInbox();
        showUndo(threadId, subject);
    });
}

function showUndo(threadId, subject) {
    clearTimeout(undoTimer);
    $("undoText").textContent = "Лист «" + subject + "» перенесено в кошик.";
    $("undoBar").hidden = false;
    $("undoTrashBtn").onclick = () => undoTrash(threadId);
    undoTimer = setTimeout(hideUndo, 20000);
}

export function hideUndo() {
    clearTimeout(undoTimer);
    $("undoBar").hidden = true;
}

async function undoTrash(threadId) {
    if (state.busy) return;
    hideUndo();
    await withBusy("Повертаю з кошика…", async () => {
        await api("/threads/" + encodeURIComponent(threadId) + "/untrash", { method: "POST" });
        setBanner("Лист повернуто. Оновлюю список…", "success");
    });
    await analyze();
    await loadInbox();
}
