// Thin fetch wrapper for the local JSON API.

let onUnauthorized = () => {};

/** Registers a callback for HTTP 401 (avoids a dependency on the status module). */
export function setUnauthorizedHandler(handler) {
    onUnauthorized = handler;
}

export async function api(path, options = {}) {
    const headers = { "X-Requested-With": "XMLHttpRequest" };
    if (options.body !== undefined) {
        headers["Content-Type"] = "application/json";
    }
    const response = await fetch("/api" + path, {
        credentials: "same-origin",
        ...options,
        headers: { ...headers, ...(options.headers || {}) }
    });
    const raw = await response.text();
    let data = null;
    if (raw) {
        try { data = JSON.parse(raw); } catch (_) { data = null; }
    }
    if (!response.ok) {
        if (response.status === 401) {
            onUnauthorized();
        }
        const message = data && data.message ? data.message : (response.statusText || "Помилка запиту");
        throw new Error(message);
    }
    return data;
}
