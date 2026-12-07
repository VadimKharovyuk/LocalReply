// Morning digest: what matters in the cached inbox, no model involved.
import { $, CATEGORY_LABELS } from "./state.js";
import { api } from "./api.js";
import { setBanner } from "./ui.js";
import { formatDate } from "./utils.js";
import { openThread } from "./inbox.js";

export function hideDigest() {
    $("digestPanel").hidden = true;
    $("digestBody").replaceChildren();
}

function digestRow(item) {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "digest-row";
    button.addEventListener("click", () => openThread(item.threadId));

    const priority = document.createElement("span");
    priority.className = "mono priority p" + item.priority;
    priority.textContent = "P" + item.priority;

    const text = document.createElement("span");
    text.className = "digest-text";
    const from = document.createElement("strong");
    from.textContent = item.fromName || item.fromEmail || "(невідомий відправник)";
    const subject = document.createElement("span");
    subject.textContent = " · " + (item.subject || "(без теми)");
    const summary = document.createElement("div");
    summary.className = "digest-summary";
    summary.textContent = item.summary || "";
    text.append(from, subject, summary);

    const date = document.createElement("span");
    date.className = "mono digest-date";
    date.textContent = formatDate(item.receivedAt);

    button.append(priority, text, date);
    return button;
}

function section(title, items) {
    const wrap = document.createElement("div");
    wrap.className = "digest-section";
    const heading = document.createElement("h3");
    heading.className = "mono";
    heading.textContent = title + " · " + items.length;
    wrap.append(heading);
    for (const item of items) {
        wrap.append(digestRow(item));
    }
    return wrap;
}

function renderDigest(digest) {
    const body = $("digestBody");
    body.replaceChildren();

    const stats = document.createElement("div");
    stats.className = "digest-stats mono";
    const parts = ["усього: " + digest.total, "потрібна відповідь: " + digest.needsReplyCount];
    for (const [category, count] of Object.entries(digest.byCategory || {})) {
        parts.push((CATEGORY_LABELS[category] || category).toLowerCase() + ": " + count);
    }
    stats.textContent = parts.join(" · ");
    body.append(stats);

    if (digest.total === 0) {
        const empty = document.createElement("div");
        empty.className = "empty";
        empty.textContent = "За цей період проаналізованих листів немає. Натисніть «Проаналізувати нові».";
        body.append(empty);
        return;
    }
    if (digest.important.length > 0) {
        body.append(section("Важливе (P4–P5)", digest.important));
    }
    if (digest.needsReply.length > 0) {
        body.append(section("Чекають на відповідь", digest.needsReply));
    }
    if (digest.important.length === 0 && digest.needsReply.length === 0) {
        const calm = document.createElement("div");
        calm.className = "empty";
        calm.textContent = "Нічого термінового: усе або інформаційне, або вже без потреби у відповіді.";
        body.append(calm);
    }
}

export async function showDigest() {
    const hours = Number($("digestHours").value) || 24;
    $("digestPanel").hidden = false;
    try {
        renderDigest(await api("/digest?hours=" + encodeURIComponent(hours)));
    } catch (error) {
        setBanner(error.message);
    }
}
